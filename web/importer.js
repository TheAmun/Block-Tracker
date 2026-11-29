// Full 1-to-1 Port of Android Block Tracker's SpreadsheetImporter.kt & GoogleDriveSheetFetcher.kt
// Supports: .xlsx (OOXML + hyperlinks + formulas), .ods (rich <text:a> links), Google Sheets HTML / ZIP exports,
// .xls (via SheetJS fallback), .csv/.tsv, HTML+XLSX Smart Chip merging, and multi-link / comma vs '+' parsing.

import {
  addLecture,
  addMaterial,
  addSubject,
  deleteMaterialsByIds,
  loadAllData,
  updateLecturesBatch,
  updateMaterialsBatch
} from './db.js';
import { isZipBytes, readZipEntries } from './zip.js';

const FILE_EXTENSION_REGEX = /\.(?:pdf|pptx?|docx?|mp4|mkv|avi|mov|xlsx?|png|jpe?g)\b/i;
const PLACEHOLDER_SET = new Set([
  'tbd', 'tba', 'n/a', 'na', 'none', 'nil', '-', '--', '—', '–', 'soon', 'pending', 'coming soon'
]);

function norm(s) {
  return String(s || '').trim().replace(/\s+/g, ' ').toLowerCase();
}

export function isSafeHttpUrl(url) {
  try {
    const u = new URL(url);
    return u.protocol === 'http:' || u.protocol === 'https:';
  } catch {
    return false;
  }
}

export function normalizeUrl(raw) {
  const trimmed = String(raw || '').trim();
  if (!trimmed) return null;
  const candidate = /^https?:\/\//i.test(trimmed) ? trimmed : `https://${trimmed}`;
  return isSafeHttpUrl(candidate) ? candidate : null;
}

function isHttpUrl(value) {
  const lower = String(value || '').trim().toLowerCase();
  return lower.startsWith('http://') || lower.startsWith('https://');
}

function unwrapGoogleRedirectUrl(rawUrl) {
  const trimmed = String(rawUrl || '').trim();
  const lower = trimmed.toLowerCase();
  if (
    !lower.startsWith('https://www.google.com/url?') &&
    !lower.startsWith('http://www.google.com/url?') &&
    !lower.startsWith('https://google.com/url?')
  ) {
    return trimmed;
  }
  try {
    const u = new URL(trimmed);
    const target = u.searchParams.get('q') || u.searchParams.get('url');
    if (target && isHttpUrl(target.trim())) return target.trim();
  } catch {
    // ignore malformed
  }
  return trimmed;
}

function sanitizeCellText(raw) {
  return String(raw || '')
    .replace(/\uFFFD/g, '')
    .replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F]/g, '')
    .trim();
}

function cleanNumericString(raw) {
  const trimmed = String(raw || '').trim();
  if (!trimmed) return '';
  const n = Number(trimmed);
  if (!Number.isNaN(n) && Number.isFinite(n) && n % 1 === 0 && n >= -1e12 && n <= 1e12) {
    return String(Math.trunc(n));
  }
  return trimmed;
}

function decodeTextSafely(bytes) {
  if (!bytes || bytes.length === 0) return '';
  if (bytes.length >= 2 && bytes[0] === 0xFF && bytes[1] === 0xFE) {
    return new TextDecoder('utf-16le').decode(bytes.subarray(2));
  }
  if (bytes.length >= 2 && bytes[0] === 0xFE && bytes[1] === 0xFF) {
    return new TextDecoder('utf-16be').decode(bytes.subarray(2));
  }
  const start = (bytes.length >= 3 && bytes[0] === 0xEF && bytes[1] === 0xBB && bytes[2] === 0xBF) ? 3 : 0;
  try {
    return new TextDecoder('utf-8', { fatal: true }).decode(bytes.subarray(start));
  } catch {
    return new TextDecoder('windows-1252').decode(bytes.subarray(start));
  }
}

function cellHasAnyContent(cell) {
  if (!cell) return false;
  if (cell.text && cell.text.trim()) return true;
  if (cell.runs && cell.runs.some((r) => (r.text && r.text.trim()) || r.hyperlink)) return true;
  if (cell.cellHyperlinks && cell.cellHyperlinks.length > 0) return true;
  return false;
}

function makeCell(text = '', runs = [], cellHyperlinks = []) {
  return { text: sanitizeCellText(text), runs, cellHyperlinks };
}

function columnRefToIndex(cellRef) {
  let col = 0;
  for (let i = 0; i < cellRef.length; i++) {
    const code = cellRef.charCodeAt(i);
    if (code >= 65 && code <= 90) col = col * 26 + (code - 64);
    else if (code >= 97 && code <= 122) col = col * 26 + (code - 96);
    else break;
  }
  return Math.max(0, col - 1);
}

function rowRefToNumber(cellRef) {
  const m = String(cellRef || '').match(/\d+/);
  return m ? parseInt(m[0], 10) : 0;
}

function extractFormulaHyperlinks(formula) {
  if (!formula || !/hyperlink/i.test(formula)) return [];
  const regex = /HYPERLINK\s*\(\s*"(https?:\/\/[^"]+)"\s*(?:[,;]\s*"([^"]*)")?\s*\)/gi;
  const out = [];
  let m;
  while ((m = regex.exec(formula)) !== null) {
    const url = unwrapGoogleRedirectUrl(m[1]);
    if (!isHttpUrl(url)) continue;
    out.push({ text: (m[2] || '').trim(), hyperlink: url });
  }
  return out;
}

function mergeAdjacentSameUrlRuns(runs) {
  if (runs.length <= 1) return runs;
  const merged = [];
  let i = 0;
  while (i < runs.length) {
    const cur = runs[i];
    if (!cur.hyperlink) {
      merged.push(cur);
      i++;
      continue;
    }
    let text = cur.text || '';
    const url = cur.hyperlink;
    let j = i + 1;
    while (j < runs.length) {
      const next = runs[j];
      if (next.hyperlink && next.hyperlink.toLowerCase() === url.toLowerCase()) {
        text += next.text || '';
        j++;
      } else if (
        !next.hyperlink &&
        !(next.text || '').trim() &&
        !(next.text || '').includes('\n') &&
        j + 1 < runs.length &&
        runs[j + 1].hyperlink &&
        runs[j + 1].hyperlink.toLowerCase() === url.toLowerCase()
      ) {
        text += (next.text || '') + (runs[j + 1].text || '');
        j += 2;
      } else {
        break;
      }
    }
    merged.push({ text, hyperlink: url });
    i = j;
  }
  return merged;
}

// ---- CSV / TSV Parser (Auto Delimiter) ----

export function parseCsvMatrix(text) {
  const clean = String(text || '').replace(/^\uFEFF/, '');
  if (!clean.trim()) return [];
  const sampleLines = clean.split(/\r?\n/).filter((l) => l.trim()).slice(0, 30);
  const candidates = [',', ';', '\t'];
  let delimiter = ',';
  let bestCount = 0;
  for (const d of candidates) {
    const cnt = sampleLines.reduce((sum, l) => sum + (l.split(d).length - 1), 0);
    if (cnt > bestCount) {
      bestCount = cnt;
      delimiter = d;
    }
  }

  const rows = [];
  let row = [];
  let cell = '';
  let inQuotes = false;

  for (let i = 0; i < clean.length; i++) {
    const ch = clean[i];
    if (inQuotes) {
      if (ch === '"') {
        if (clean[i + 1] === '"') {
          cell += '"';
          i++;
        } else {
          inQuotes = false;
        }
      } else {
        cell += ch;
      }
    } else if (ch === '"') {
      inQuotes = true;
    } else if (ch === delimiter) {
      row.push(makeCell(cell));
      cell = '';
    } else if (ch === '\r' || ch === '\n') {
      if (ch === '\r' && clean[i + 1] === '\n') i++;
      row.push(makeCell(cell));
      if (row.some(cellHasAnyContent)) rows.push(row);
      row = [];
      cell = '';
    } else {
      cell += ch;
    }
  }
  if (cell.length > 0 || row.length > 0) {
    row.push(makeCell(cell));
    if (row.some(cellHasAnyContent)) rows.push(row);
  }
  return rows;
}

// ---- HTML Spreadsheet Parser (Google Sheets htmlview / pubhtml / zipped HTML export) ----

function looksLikeGoogleLoginHtml(text) {
  const sample = String(text || '').slice(0, 10000).toLowerCase();
  return sample.includes('accounts.google.com/servicelogin') ||
    sample.includes('accounts.google.com/v3/signin') ||
    sample.includes('sign in - google accounts') ||
    sample.includes('you need access') ||
    sample.includes('request access');
}

function looksLikeHtmlSpreadsheet(text) {
  const sample = String(text || '').slice(0, 10000).toLowerCase();
  if (!sample.includes('<!doctype html') && !sample.includes('<html') && !sample.includes('<table')) return false;
  const lower = String(text || '').toLowerCase();
  return lower.includes('<table') && lower.includes('<td') && !looksLikeGoogleLoginHtml(text);
}

function extractRunsFromHtmlNode(node, activeHref, runs) {
  if (node.nodeType === 3) { // TEXT_NODE
    const txt = node.nodeValue || '';
    if (txt) runs.push({ text: txt, hyperlink: activeHref });
    return;
  }
  if (node.nodeType !== 1) return; // ELEMENT_NODE
  const tag = node.tagName.toLowerCase();
  if (tag === 'script' || tag === 'style' || tag === 'svg') return;
  if (tag === 'br') {
    runs.push({ text: '\n', hyperlink: null });
    return;
  }

  let href = activeHref;
  if (tag === 'a') {
    const rawHref = node.getAttribute('href');
    if (rawHref) {
      const unwrapped = unwrapGoogleRedirectUrl(rawHref);
      if (isHttpUrl(unwrapped)) href = unwrapped;
    }
  }

  const isBlock = tag === 'div' || tag === 'p' || tag === 'li';
  if (isBlock && runs.length > 0) {
    const last = runs[runs.length - 1];
    if (last && !(last.text || '').endsWith('\n')) {
      runs.push({ text: '\n', hyperlink: null });
    }
  }

  for (const child of node.childNodes) {
    extractRunsFromHtmlNode(child, href, runs);
  }
}

function parseHtmlTables(htmlText) {
  const doc = new DOMParser().parseFromString(htmlText, 'text/html');
  const tables = [...doc.querySelectorAll('table')];
  const parsedGrids = [];

  for (const table of tables) {
    const grid = [];
    const activeRowspans = new Map();
    const trList = [...table.querySelectorAll('tr')];

    for (const tr of trList) {
      // Skip Google Sheets thead / freeze-bar spacer rows
      if (tr.closest('thead')) continue;
      const trClass = (tr.className || '').toLowerCase();
      if (trClass.includes('freezebar')) continue;

      const row = [];
      let colCursor = 0;
      let sawTd = false;

      const consumeSpans = () => {
        while (activeRowspans.has(colCursor)) {
          row.push(makeCell(''));
          const rem = activeRowspans.get(colCursor);
          if (rem <= 1) activeRowspans.delete(colCursor);
          else activeRowspans.set(colCursor, rem - 1);
          colCursor++;
        }
      };

      for (const cellEl of tr.children) {
        const tag = cellEl.tagName.toLowerCase();
        // Skip Google Sheets row-number header <th> cells
        if (tag === 'th') continue;
        if (tag !== 'td') continue;
        const cls = (cellEl.className || '').toLowerCase();
        if (cls.includes('freezebar-cell') || cls.includes('row-header')) continue;

        sawTd = true;
        consumeSpans();

        const colspan = Math.max(1, Math.min(20, parseInt(cellEl.getAttribute('colspan') || '1', 10) || 1));
        const rowspan = Math.max(1, Math.min(50, parseInt(cellEl.getAttribute('rowspan') || '1', 10) || 1));

        const runs = [];
        extractRunsFromHtmlNode(cellEl, null, runs);
        const mergedRuns = mergeAdjacentSameUrlRuns(runs);
        const fullText = sanitizeCellText(mergedRuns.map((r) => r.text).join(''));
        row.push({ text: fullText, runs: mergedRuns, cellHyperlinks: [] });

        for (let c = 1; c < colspan; c++) row.push(makeCell(''));
        if (rowspan > 1) {
          for (let c = colCursor; c < colCursor + colspan; c++) {
            activeRowspans.set(c, rowspan - 1);
          }
        }
        colCursor += colspan;
      }

      if (sawTd) {
        // Consume any trailing active rowspans
        let maxSpanCol = -1;
        for (const k of activeRowspans.keys()) maxSpanCol = Math.max(maxSpanCol, k);
        while (colCursor <= maxSpanCol) {
          if (activeRowspans.has(colCursor)) {
            row.push(makeCell(''));
            const rem = activeRowspans.get(colCursor);
            if (rem <= 1) activeRowspans.delete(colCursor);
            else activeRowspans.set(colCursor, rem - 1);
          } else {
            row.push(makeCell(''));
          }
          colCursor++;
        }
        while (row.length > 0 && !cellHasAnyContent(row[row.length - 1])) row.pop();
        if (row.some(cellHasAnyContent)) grid.push(row);
      }
    }

    if (grid.length > 0) parsedGrids.push(grid);
  }

  return parsedGrids;
}

// ---- OOXML (.xlsx) & OpenDocument (.ods) Native Parsers ----

function parseXml(bytes) {
  const text = decodeTextSafely(bytes);
  return new DOMParser().parseFromString(text, 'application/xml');
}

function getAttrAnyNs(el, localName) {
  for (let i = 0; i < el.attributes.length; i++) {
    const a = el.attributes[i];
    const name = a.localName || a.name.split(':').pop();
    if (name === localName) return a.value;
  }
  return null;
}

function extractRelsMap(xmlBytes) {
  const map = new Map();
  if (!xmlBytes) return map;
  const doc = parseXml(xmlBytes);
  const rels = doc.getElementsByTagName('*');
  for (const el of rels) {
    const local = el.localName || el.tagName.split(':').pop();
    if (local === 'Relationship') {
      const id = el.getAttribute('Id');
      const target = el.getAttribute('Target');
      if (id && target) map.set(id, target);
    }
  }
  return map;
}

function parseSharedStringsXml(xmlBytes) {
  if (!xmlBytes) return [];
  const doc = parseXml(xmlBytes);
  const out = [];
  const all = doc.getElementsByTagName('*');
  for (const el of all) {
    const local = el.localName || el.tagName.split(':').pop();
    if (local !== 'si') continue;
    let text = '';
    const walk = (node) => {
      if (node.nodeType !== 1) return;
      const tag = node.localName || node.tagName.split(':').pop();
      if (tag === 'rPh') return;
      if (tag === 't') {
        text += node.textContent || '';
        return;
      }
      for (const ch of node.childNodes) walk(ch);
    };
    walk(el);
    out.push(sanitizeCellText(text));
  }
  return out;
}

function parseXlsxWorksheetXml(sheetBytes, sharedStrings, sheetRels) {
  const doc = parseXml(sheetBytes);
  const hyperlinksByCoord = new Map();

  // Extract <hyperlink ref="..." r:id="..."/>
  const allEls = doc.getElementsByTagName('*');
  for (const el of allEls) {
    const local = el.localName || el.tagName.split(':').pop();
    if (local === 'hyperlink') {
      const ref = el.getAttribute('ref');
      const relId = getAttrAnyNs(el, 'id');
      const rawTarget = relId ? sheetRels.get(relId) : null;
      const target = rawTarget ? unwrapGoogleRedirectUrl(rawTarget) : null;
      if (ref && target && isHttpUrl(target)) {
        const firstRef = ref.split(':')[0].trim();
        const coord = `${rowRefToNumber(firstRef)}:${columnRefToIndex(firstRef)}`;
        if (!hyperlinksByCoord.has(coord)) hyperlinksByCoord.set(coord, []);
        const list = hyperlinksByCoord.get(coord);
        if (!list.some((u) => u.toLowerCase() === target.toLowerCase())) list.push(target);
      }
    }
  }

  const rows = [];
  let seqRow = 0;
  for (const el of allEls) {
    const local = el.localName || el.tagName.split(':').pop();
    if (local !== 'row') continue;
    seqRow++;
    const rowNum = parseInt(el.getAttribute('r') || '', 10) || seqRow;
    seqRow = rowNum;

    const cellMap = new Map();
    let maxCol = -1;
    let nextSeqCol = 0;

    for (const cEl of el.children) {
      const cLocal = cEl.localName || cEl.tagName.split(':').pop();
      if (cLocal !== 'c') continue;
      const ref = cEl.getAttribute('r');
      const colIdx = ref ? columnRefToIndex(ref) : nextSeqCol;
      nextSeqCol = colIdx + 1;
      maxCol = Math.max(maxCol, colIdx);

      const cellType = cEl.getAttribute('t');
      let vText = '';
      let inlineText = '';
      let formulaText = '';

      for (const ch of cEl.children) {
        const chTag = ch.localName || ch.tagName.split(':').pop();
        if (chTag === 'v') vText += ch.textContent || '';
        else if (chTag === 'f') formulaText += ch.textContent || '';
        else if (chTag === 'is') inlineText += ch.textContent || '';
      }

      let resolved = '';
      if (cellType === 's') {
        const idx = parseInt(vText.trim(), 10);
        resolved = (!Number.isNaN(idx) && idx >= 0 && idx < sharedStrings.length) ? sharedStrings[idx] : '';
      } else if (cellType === 'inlineStr') {
        resolved = inlineText;
      } else if (cellType === 'str') {
        resolved = vText;
      } else if (cellType === 'b') {
        resolved = vText.trim() === '1' ? 'TRUE' : 'FALSE';
      } else {
        resolved = cleanNumericString(vText);
      }

      const cleanText = sanitizeCellText(resolved);
      const rawFormulaRuns = extractFormulaHyperlinks(formulaText);
      const formulaRuns = (rawFormulaRuns.length === 1 && !rawFormulaRuns[0].text && cleanText)
        ? [{ text: cleanText, hyperlink: rawFormulaRuns[0].hyperlink }]
        : rawFormulaRuns;

      const coordLinks = hyperlinksByCoord.get(`${rowNum}:${colIdx}`) || [];
      cellMap.set(colIdx, { text: cleanText, runs: formulaRuns, cellHyperlinks: coordLinks });
    }

    if (maxCol >= 0) {
      const rowArr = [];
      for (let c = 0; c <= maxCol; c++) {
        rowArr.push(cellMap.get(c) || makeCell(''));
      }
      if (rowArr.some(cellHasAnyContent)) rows.push(rowArr);
    }
  }
  return rows;
}

function parseOdsContentXml(xmlBytes) {
  const doc = parseXml(xmlBytes);
  const grids = [];
  const all = doc.getElementsByTagName('*');

  for (const el of all) {
    const local = el.localName || el.tagName.split(':').pop();
    if (local !== 'table') continue;
    const tableRows = [];

    for (const rowEl of el.children) {
      const rLocal = rowEl.localName || rowEl.tagName.split(':').pop();
      if (rLocal !== 'table-row') continue;
      const repeatRows = Math.max(1, Math.min(50, parseInt(getAttrAnyNs(rowEl, 'number-rows-repeated') || '1', 10) || 1));
      const row = [];

      for (const cellEl of rowEl.children) {
        const cLocal = cellEl.localName || cellEl.tagName.split(':').pop();
        if (cLocal === 'covered-table-cell') {
          const rep = Math.max(1, Math.min(50, parseInt(getAttrAnyNs(cellEl, 'number-columns-repeated') || '1', 10) || 1));
          for (let k = 0; k < rep; k++) row.push(makeCell(''));
          continue;
        }
        if (cLocal !== 'table-cell') continue;
        const repCols = Math.max(1, Math.min(50, parseInt(getAttrAnyNs(cellEl, 'number-columns-repeated') || '1', 10) || 1));
        const formula = getAttrAnyNs(cellEl, 'formula') || '';

        const runs = [];
        let pCount = 0;
        const walkCell = (node, href) => {
          if (node.nodeType === 3) {
            const t = node.nodeValue || '';
            if (t) runs.push({ text: t, hyperlink: href });
            return;
          }
          if (node.nodeType !== 1) return;
          const tag = node.localName || node.tagName.split(':').pop();
          if (tag === 'p') {
            if (pCount > 0) runs.push({ text: '\n', hyperlink: null });
            pCount++;
          } else if (tag === 's') {
            const cnt = Math.max(1, Math.min(20, parseInt(getAttrAnyNs(node, 'c') || '1', 10) || 1));
            runs.push({ text: ' '.repeat(cnt), hyperlink: href });
            return;
          } else if (tag === 'tab') {
            runs.push({ text: ' ', hyperlink: href });
            return;
          } else if (tag === 'line-break') {
            runs.push({ text: '\n', hyperlink: null });
            return;
          }
          let nextHref = href;
          if (tag === 'a') {
            const rawHref = getAttrAnyNs(node, 'href');
            if (rawHref) {
              const unwrapped = unwrapGoogleRedirectUrl(rawHref);
              if (isHttpUrl(unwrapped)) nextHref = unwrapped;
            }
          }
          for (const ch of node.childNodes) walkCell(ch, nextHref);
        };
        walkCell(cellEl, null);

        const cleanFull = sanitizeCellText(runs.map((r) => r.text).join(''));
        let finalRuns = runs.some((r) => r.hyperlink) ? mergeAdjacentSameUrlRuns(runs) : [];
        if (finalRuns.length === 0 && formula) {
          const fRuns = extractFormulaHyperlinks(formula);
          finalRuns = (fRuns.length === 1 && !fRuns[0].text && cleanFull)
            ? [{ text: cleanFull, hyperlink: fRuns[0].hyperlink }]
            : fRuns;
        }
        const parsedCell = { text: cleanFull, runs: finalRuns, cellHyperlinks: [] };
        for (let k = 0; k < repCols; k++) row.push(parsedCell);
      }

      while (row.length > 0 && !cellHasAnyContent(row[row.length - 1])) row.pop();
      if (row.some(cellHasAnyContent)) {
        for (let k = 0; k < repeatRows; k++) tableRows.push(row);
      }
    }

    if (tableRows.length > 0) grids.push(tableRows);
  }
  return pickBestGrid(grids);
}

async function parseZipSpreadsheet(bytes) {
  const entries = await readZipEntries(bytes, (name) =>
    name === 'xl/sharedstrings.xml' ||
    name === 'xl/workbook.xml' ||
    name === 'xl/_rels/workbook.xml.rels' ||
    name.startsWith('xl/worksheets/') ||
    name === 'content.xml' ||
    name.endsWith('.html') ||
    name.endsWith('.htm')
  );

  // 1. OpenDocument (.ods)
  const hasXl = [...entries.keys()].some((k) => k.startsWith('xl/'));
  if (entries.has('content.xml') && !hasXl) {
    return parseOdsContentXml(entries.get('content.xml'));
  }

  // 2. Google Sheets Zipped HTML export (export?format=zip)
  const htmlEntries = [...entries.entries()]
    .filter(([k]) => (k.endsWith('.html') || k.endsWith('.htm')) && !k.startsWith('__macosx/'))
    .sort(([a], [b]) => a.localeCompare(b));
  if (htmlEntries.length > 0 && !hasXl) {
    const grids = htmlEntries.flatMap(([, b]) => parseHtmlTables(decodeTextSafely(b)));
    return pickBestGrid(grids);
  }

  // 3. OOXML (.xlsx)
  const sharedStrings = parseSharedStringsXml(entries.get('xl/sharedstrings.xml'));
  const sheetPaths = [...entries.keys()]
    .filter((k) => k.startsWith('xl/worksheets/sheet') && k.endsWith('.xml'))
    .sort();

  if (sheetPaths.length === 0) {
    throw new Error('No Excel worksheet found in this file.');
  }

  const grids = [];
  for (const path of sheetPaths) {
    const fileName = path.split('/').pop();
    const dir = path.slice(0, path.lastIndexOf('/'));
    const relsPath = `${dir}/_rels/${fileName}.rels`;
    const sheetRels = extractRelsMap(entries.get(relsPath));
    const g = parseXlsxWorksheetXml(entries.get(path), sharedStrings, sheetRels);
    if (g.length > 0) grids.push(g);
  }
  return pickBestGrid(grids);
}

// ---- Exact Android Header Detection & Row Mapping (findBestHeader + mapGridToLectures) ----

function findBestHeader(grid) {
  let best = null;
  const limit = Math.min(80, grid.length);

  for (let rIdx = 0; rIdx < limit; rIdx++) {
    const row = grid[rIdx] || [];
    let sCol = -1, lCol = -1, wCol = -1, dCol = -1, tCol = -1;
    const mCols = [];

    row.forEach((cell, idx) => {
      const cleaned = String(cell?.text || '')
        .trim()
        .toLowerCase()
        .replace(/[_\-]+/g, ' ')
        .replace(/\s+/g, ' ');
      if (!cleaned) return;

      // Skip summary count columns (e.g. "No. of Lectures", "Total Lectures", "#")
      if (
        cleaned.includes('total') ||
        cleaned.includes('count') ||
        cleaned.startsWith('no ') ||
        cleaned.startsWith('no.') ||
        cleaned.startsWith('number of') ||
        cleaned.startsWith('#')
      ) {
        return;
      }

      if (
        sCol === -1 && (
          cleaned === 'subject' || cleaned === 'subjects' || cleaned === 'course' ||
          cleaned === 'module' || cleaned === 'discipline' || cleaned === 'department' ||
          cleaned === 'المادة' || cleaned === 'الماده' || cleaned.includes('subject')
        )
      ) {
        sCol = idx;
      } else if (
        lCol === -1 && (
          cleaned === 'lecture name' || cleaned === 'lecture' || cleaned === 'lecture title' ||
          cleaned === 'title' || cleaned === 'topic' || cleaned === 'name' ||
          cleaned === 'session' || cleaned === 'session name' ||
          cleaned === 'المحاضرة' || cleaned === 'اسم المحاضرة' || cleaned.includes('lecture')
        )
      ) {
        lCol = idx;
      } else if (
        wCol === -1 && (
          cleaned === 'week' || cleaned === 'wk' || cleaned.startsWith('week') ||
          cleaned === 'الأسبوع' || cleaned === 'اسبوع'
        )
      ) {
        wCol = idx;
      } else if (
        dCol === -1 && (
          cleaned === 'day' || cleaned === 'weekday' || cleaned.startsWith('day') ||
          cleaned === 'اليوم'
        )
      ) {
        dCol = idx;
      } else if (
        tCol === -1 && (
          cleaned === 'type' || cleaned === 'session type' || cleaned === 'category' ||
          cleaned === 'kind' || cleaned === 'النوع' || cleaned.includes('type')
        )
      ) {
        tCol = idx;
      } else if (
        cleaned === 'material' || cleaned === 'materials' || cleaned === 'link' ||
        cleaned === 'links' || cleaned === 'resource' || cleaned === 'resources' ||
        cleaned === 'file' || cleaned === 'files' || cleaned === 'slides' ||
        cleaned === 'reference' || cleaned === 'references' || cleaned === 'url' ||
        cleaned === 'urls' || cleaned === 'attachment' || cleaned === 'attachments' ||
        cleaned === 'video' || cleaned === 'videos' || cleaned === 'recording' ||
        cleaned === 'recordings' || cleaned === 'ملف' || cleaned === 'الملفات' ||
        cleaned.includes('material') || cleaned.includes('link') || cleaned.includes('slide')
      ) {
        mCols.push(idx);
      }
    });

    const extraCols = [wCol >= 0, dCol >= 0, mCols.length > 0, tCol >= 0].filter(Boolean).length;
    let score = 0;
    if (sCol >= 0 && lCol >= 0) score = 10 + extraCols * 2;
    else if ((sCol >= 0 || lCol >= 0) && extraCols >= 2) score = 5 + extraCols;

    if (score > 0 && (!best || score > best.score)) {
      best = {
        rowIndex: rIdx,
        subjectCol: sCol,
        lectureCol: lCol,
        weekCol: wCol,
        dayCol: dCol,
        materialCols: mCols,
        typeCol: tCol,
        score
      };
    }
  }
  return best;
}

function pickBestGrid(grids) {
  if (!grids || grids.length === 0) return [];
  if (grids.length === 1) return grids[0];

  let bestGrid = grids[0];
  let bestScore = -1;
  let bestRows = -1;
  for (const g of grids) {
    const h = findBestHeader(g);
    const score = h ? h.score : 0;
    const dataRows = h ? Math.max(0, g.length - h.rowIndex - 1) : g.length;
    if (score > bestScore || (score === bestScore && dataRows > bestRows)) {
      bestScore = score;
      bestRows = dataRows;
      bestGrid = g;
    }
  }
  return bestGrid;
}

// ---- Exact Android Material Cell Parser (parseMaterialCell) ----

function isPlaceholderMaterial(text) {
  const cleaned = String(text || '').trim().toLowerCase();
  if (!cleaned) return true;
  return PLACEHOLDER_SET.has(cleaned);
}

function stripEdgeSeparators(text) {
  return String(text || '').replace(/^[\s,;|+\-/&·]+|[\s,;|+\-/&·]+$/g, '');
}

function normalizeMaterialDisplay(text) {
  return String(text || '')
    .trim()
    .replace(/\s*,\s*/g, ', ')
    .replace(/\s+/g, ' ')
    .replace(/^[\s,;]+|[\s,;]+$/g, '');
}

function deriveLinkTitle(url) {
  try {
    const host = new URL(url).hostname.toLowerCase().replace(/^www\./, '');
    if (host.includes('youtu.be') || host.includes('youtube.com')) return 'YouTube Video';
    if (host.includes('drive.google.com')) return 'Google Drive File';
    if (host.includes('docs.google.com')) return 'Google Docs';
    if (host.includes('dropbox.com')) return 'Dropbox File';
    if (host.includes('onedrive') || host.includes('sharepoint')) return 'OneDrive File';
    if (host.includes('t.me') || host.includes('telegram')) return 'Telegram Resource';
    if (host) return host;
  } catch {
    // ignore
  }
  return 'Study Link';
}

function expandInlineUrls(runs) {
  const urlRegex = /https?:\/\/[^\s,;"'<>+]+/gi;
  const out = [];
  for (const run of runs) {
    const existingHref = run.hyperlink ? unwrapGoogleRedirectUrl(run.hyperlink) : null;
    if (existingHref && isHttpUrl(existingHref)) {
      out.push({ text: run.text || '', hyperlink: existingHref });
      continue;
    }
    const text = run.text || '';
    urlRegex.lastIndex = 0;
    let cursor = 0;
    let m;
    let found = false;
    while ((m = urlRegex.exec(text)) !== null) {
      found = true;
      if (m.index > cursor) {
        out.push({ text: text.slice(cursor, m.index), hyperlink: null });
      }
      const rawMatch = m[0];
      const trimmedMatch = rawMatch.replace(/[.)\],;]+$/, '');
      const cleanUrl = unwrapGoogleRedirectUrl(trimmedMatch);
      out.push({ text: cleanUrl, hyperlink: cleanUrl });
      if (trimmedMatch.length < rawMatch.length) {
        out.push({ text: rawMatch.slice(trimmedMatch.length), hyperlink: null });
      }
      cursor = m.index + rawMatch.length;
    }
    if (!found) {
      if (text) out.push({ text, hyperlink: null });
    } else if (cursor < text.length) {
      out.push({ text: text.slice(cursor), hyperlink: null });
    }
  }
  return out;
}

function splitRunsIntoMaterialGroups(runs) {
  const groups = [];
  let current = [];

  const flush = () => {
    if (current.some((r) => r.hyperlink || (r.text && r.text.trim()))) {
      groups.push(current);
    }
    current = [];
  };

  // Split on newlines, " + ", or ".pdf+..." without breaking "Gram+" or "Na+"
  const internalPlusSplit = /(?:\r?\n|\s+\+\s+|(?<=\.(?:pdf|pptx?|docx?|mp4|mkv|avi|xlsx?|png|jpe?g)|\))\s*\+\s*)/i;

  runs.forEach((run, idx) => {
    if (run.hyperlink) {
      current.push(run);
      return;
    }
    const prevIsLink = idx > 0 && Boolean(runs[idx - 1].hyperlink);
    const nextIsLink = idx + 1 < runs.length && Boolean(runs[idx + 1].hyperlink);
    let text = run.text || '';

    if (prevIsLink && /^\s*\+\s*/.test(text)) {
      flush();
      text = text.replace(/^\s*\+\s*/, '');
    }

    const endsWithPlusBeforeLink = nextIsLink && /\s*\+\s*$/.test(text);
    if (endsWithPlusBeforeLink) {
      text = text.replace(/\s*\+\s*$/, '');
    }

    const parts = text.split(internalPlusSplit);
    parts.forEach((part, pIdx) => {
      if (pIdx > 0) flush();
      if (part) current.push({ text: part, hyperlink: null });
    });

    if (endsWithPlusBeforeLink) flush();
  });

  flush();
  return groups;
}

function attachCellLevelHyperlinks(runs, extraLinks) {
  if (runs.length === 0) {
    extraLinks.forEach((url) => runs.push({ text: '', hyperlink: url }));
    return;
  }

  const hasInlineLink = runs.some((r) => r.hyperlink);
  if (!hasInlineLink) {
    const groups = splitRunsIntoMaterialGroups(runs);
    if (groups.length === 1 && extraLinks.length === 1) {
      const combined = runs.map((r) => r.text).join('');
      runs.length = 0;
      runs.push({ text: combined, hyperlink: extraLinks[0] });
      return;
    }
    if (groups.length >= 2 && extraLinks.length === 1) {
      let targetIdx = groups.findIndex((g) => FILE_EXTENSION_REGEX.test(g.map((r) => r.text).join('')));
      if (targetIdx < 0) targetIdx = 0;
      runs.length = 0;
      groups.forEach((g, idx) => {
        if (idx > 0) runs.push({ text: ' + ', hyperlink: null });
        const txt = g.map((r) => r.text).join('');
        runs.push({ text: txt, hyperlink: idx === targetIdx ? extraLinks[0] : null });
      });
      return;
    }
    if (groups.length === extraLinks.length) {
      runs.length = 0;
      groups.forEach((g, idx) => {
        if (idx > 0) runs.push({ text: ' + ', hyperlink: null });
        runs.push({ text: g.map((r) => r.text).join(''), hyperlink: extraLinks[idx] });
      });
      return;
    }
    const combined = runs.map((r) => r.text).join('');
    runs.length = 0;
    runs.push({ text: combined, hyperlink: extraLinks[0] });
    for (let i = 1; i < extraLinks.length; i++) {
      runs.push({ text: '', hyperlink: extraLinks[i] });
    }
    return;
  }

  let cursor = 0;
  for (let i = 0; i < runs.length && cursor < extraLinks.length; i++) {
    if (!runs[i].hyperlink) {
      const cleaned = stripEdgeSeparators(runs[i].text);
      if (!isPlaceholderMaterial(cleaned)) {
        runs[i] = { text: cleaned, hyperlink: extraLinks[cursor++] };
      }
    }
  }
  while (cursor < extraLinks.length) {
    runs.push({ text: '', hyperlink: extraLinks[cursor++] });
  }
}

function extractCommaModifierForLink(textAfter, hasFollowing) {
  const trimmed = String(textAfter || '').trim();
  if (!trimmed) return null;
  if (!hasFollowing) {
    const cleaned = stripEdgeSeparators(trimmed);
    return isPlaceholderMaterial(cleaned) ? null : cleaned;
  }
  if (trimmed.startsWith(',')) {
    const after = trimmed.slice(1).trim();
    if (!after) return null;
    const commaIdx = after.indexOf(',');
    const candidate = commaIdx > 0 ? after.slice(0, commaIdx) : after;
    const mod = stripEdgeSeparators(candidate);
    if (mod && !isPlaceholderMaterial(mod) && !candidate.trim().endsWith(':') && !candidate.trim().endsWith('-')) {
      return mod;
    }
  }
  return null;
}

function extractPrefixLabelForRawUrl(textBefore, hasPreceding) {
  let candidate = String(textBefore || '');
  if (hasPreceding) {
    candidate = candidate.split(',').pop().split(';').pop().split('|').pop();
  }
  candidate = candidate.trim();
  if (!candidate) return null;
  if (/[:\-–—]$/.test(candidate)) {
    const clean = candidate.replace(/[:\-–—\s]+$/, '').trim();
    if (clean && !isPlaceholderMaterial(clean)) return clean;
  }
  return null;
}

function convertGroupToMaterials(group) {
  const linkedIndices = [];
  group.forEach((r, idx) => {
    if (r.hyperlink) linkedIndices.push(idx);
  });

  if (linkedIndices.length === 0) {
    const combined = normalizeMaterialDisplay(group.map((r) => r.text).join(''));
    if (isPlaceholderMaterial(combined)) return [];
    return [{ title: combined.slice(0, 90), type: 'TEXT', content: combined }];
  }

  if (linkedIndices.length === 1) {
    const linkIdx = linkedIndices[0];
    const linkRun = group[linkIdx];
    const url = linkRun.hyperlink;
    const linkTextRaw = (linkRun.text || '').trim();
    const isRawUrl = !linkTextRaw || isHttpUrl(linkTextRaw);
    const before = group.slice(0, linkIdx).map((r) => r.text).join('').trim();
    const after = group.slice(linkIdx + 1).map((r) => r.text).join('').trim();

    let title;
    if (isRawUrl) {
      const cleanPrefix = before.replace(/[:\-—–\s]+$/, '').trim();
      if (cleanPrefix && !after && !isPlaceholderMaterial(cleanPrefix)) {
        title = normalizeMaterialDisplay(cleanPrefix);
      } else {
        let combined = '';
        if (before) combined += `${before} `;
        combined += deriveLinkTitle(url);
        if (after) {
          if (!after.startsWith(',') && !after.startsWith(';')) combined += ' ';
          combined += after;
        }
        title = normalizeMaterialDisplay(combined);
      }
    } else {
      title = normalizeMaterialDisplay(group.map((r) => r.text).join(''));
    }

    const finalTitle = isPlaceholderMaterial(title) ? deriveLinkTitle(url) : title.slice(0, 90);
    return [{ title: finalTitle, type: 'LINK', content: url }];
  }

  const results = [];
  for (let pos = 0; pos < linkedIndices.length; pos++) {
    const idx = linkedIndices[pos];
    const run = group[idx];
    const url = run.hyperlink;
    const rawLabel = (run.text || '').trim();
    const isRawUrl = !rawLabel || isHttpUrl(rawLabel);

    const prevBound = pos === 0 ? 0 : linkedIndices[pos - 1] + 1;
    const betweenPrev = group.slice(prevBound, idx).map((r) => r.text).join('');
    const nextBound = pos === linkedIndices.length - 1 ? group.length : linkedIndices[pos + 1];
    const betweenNext = group.slice(idx + 1, nextBound).map((r) => r.text).join('');

    const suffix = extractCommaModifierForLink(betweenNext, pos < linkedIndices.length - 1);
    const prefix = isRawUrl ? extractPrefixLabelForRawUrl(betweenPrev, pos > 0) : null;

    let baseTitle = !isRawUrl
      ? normalizeMaterialDisplay(rawLabel)
      : (prefix ? normalizeMaterialDisplay(prefix) : deriveLinkTitle(url));
    const fullTitle = suffix ? normalizeMaterialDisplay(`${baseTitle}, ${suffix}`) : baseTitle;
    const finalTitle = isPlaceholderMaterial(fullTitle) ? deriveLinkTitle(url) : fullTitle.slice(0, 90);
    results.push({ title: finalTitle, type: 'LINK', content: url });
  }
  return results;
}

function disambiguateDuplicateLinkTitles(items) {
  const counts = new Map();
  for (const it of items) {
    if (it.type !== 'LINK') continue;
    const k = it.title.toLowerCase();
    counts.set(k, (counts.get(k) || 0) + 1);
  }
  const seen = new Map();
  return items.map((it) => {
    if (it.type !== 'LINK') return it;
    const k = it.title.toLowerCase();
    if ((counts.get(k) || 0) > 1) {
      const n = (seen.get(k) || 0) + 1;
      seen.set(k, n);
      return { ...it, title: `${it.title} (${n})`.slice(0, 90) };
    }
    return it;
  });
}

function parseMaterialCell(cell) {
  if (!cellHasAnyContent(cell)) return [];
  const baseRuns = (cell.runs && cell.runs.length > 0)
    ? cell.runs
    : (cell.text ? [{ text: cell.text, hyperlink: null }] : []);

  const expanded = expandInlineUrls(baseRuns);
  const existingUrls = new Set(expanded.filter((r) => r.hyperlink).map((r) => r.hyperlink.toLowerCase()));
  const extraLinks = (cell.cellHyperlinks || [])
    .map(unwrapGoogleRedirectUrl)
    .filter((u) => isHttpUrl(u) && !existingUrls.has(u.toLowerCase()));

  if (extraLinks.length > 0) {
    attachCellLevelHyperlinks(expanded, extraLinks);
  }

  const normalized = mergeAdjacentSameUrlRuns(expanded);
  if (normalized.length === 0) return [];

  const groups = splitRunsIntoMaterialGroups(normalized);
  const rawMaterials = [];
  for (const g of groups) {
    rawMaterials.push(...convertGroupToMaterials(g));
  }

  const deduped = [];
  const seenKeys = new Set();
  for (const item of rawMaterials) {
    const key = `${item.type}||${item.content.trim().toLowerCase()}`;
    if (!seenKeys.has(key)) {
      seenKeys.add(key);
      deduped.push(item);
    }
  }
  return disambiguateDuplicateLinkTitles(deduped);
}

function mapGridToLectures(grid) {
  if (!grid || grid.length === 0) {
    throw new Error('No readable rows were found in this spreadsheet.');
  }

  const header = findBestHeader(grid);
  const subjectCol = header ? (header.subjectCol >= 0 ? header.subjectCol : 0) : 0;
  const lectureCol = header ? (header.lectureCol >= 0 ? header.lectureCol : (subjectCol === 0 ? 1 : 0)) : 1;
  const weekCol = header ? header.weekCol : 2;
  const dayCol = header ? header.dayCol : 3;
  const materialCols = header ? header.materialCols : [];
  const typeCol = header ? header.typeCol : 4;
  const dataRows = header ? grid.slice(header.rowIndex + 1) : grid;

  const rows = [];
  let skippedInvalidRows = 0;
  let lastValidWeek = null;

  dataRows.forEach((row, dataIdx) => {
    if (!row || !row.some(cellHasAnyContent)) return;
    const subject = String(row[subjectCol]?.text || '').trim();
    const lectureName = String(row[lectureCol]?.text || '').trim();

    if (!subject || !lectureName) {
      skippedInvalidRows++;
      return;
    }

    // Skip repeated header rows or summary "Total | 70" rows
    if (
      subject.toLowerCase() === 'subject' &&
      (lectureName.toLowerCase() === 'lecture name' || lectureName.toLowerCase() === 'lecture')
    ) {
      return;
    }
    if (subject.toLowerCase() === 'total' && /^\d+$/.test(lectureName)) {
      return;
    }

    const weekRaw = weekCol >= 0 ? String(row[weekCol]?.text || '').trim() : '';
    let week;
    if (!weekRaw && lastValidWeek != null) {
      week = lastValidWeek;
    } else {
      const m = weekRaw.match(/\d+/);
      week = m ? Math.max(1, Math.min(52, parseInt(m[0], 10))) : 1;
      lastValidWeek = week;
    }

    const day = dayCol >= 0 ? String(row[dayCol]?.text || '').trim() : '';
    const typeRaw = typeCol >= 0 ? String(row[typeCol]?.text || '').trim() : '';
    const typeSource = typeRaw || lectureName;
    const isLab = /\b(lab|practical|tutorial|clinical|workshop|معمل|عملي)\b/i.test(typeSource);

    const materials = [];
    for (const col of materialCols) {
      materials.push(...parseMaterialCell(row[col]));
    }

    rows.push({
      rowIndex: dataIdx + 1,
      subject,
      lectureName,
      week,
      day,
      type: isLab ? 'LAB' : 'LECTURE',
      materials
    });
  });

  if (rows.length === 0) {
    throw new Error('No valid lecture rows found. Ensure your sheet has Subject and Lecture Name columns.');
  }

  return { rows, skippedInvalidRows };
}

// ---- Merge HTML multi-links + XLSX Smart Chip links (exact Android mergeParsedSpreadsheets) ----

function mergeRowMaterials(primaryMaterials, supplementLinks) {
  const normBase = (s) => norm(s).split(',')[0].trim();
  const merged = [...primaryMaterials];
  const existingUrls = new Set(
    merged.filter((m) => m.type === 'LINK').map((m) => m.content.trim().toLowerCase())
  );
  const extraLinks = supplementLinks.filter((l) => !existingUrls.has(l.content.trim().toLowerCase()));
  if (extraLinks.length === 0) return primaryMaterials;

  for (const supLink of extraLinks) {
    const urlKey = supLink.content.trim().toLowerCase();
    if (existingUrls.has(urlKey)) continue;
    const supNorm = norm(supLink.title);
    const supBase = normBase(supLink.title);

    let targetIdx = merged.findIndex((m) => m.type === 'TEXT' && norm(m.title) === supNorm);
    if (targetIdx < 0) {
      targetIdx = merged.findIndex((m) => {
        if (m.type !== 'TEXT') return false;
        const mNorm = norm(m.title);
        const mBase = normBase(m.title);
        return (mBase.length >= 4 && mBase === supBase) ||
          (mNorm.length >= 4 && supNorm.length >= 4 && (mNorm.includes(supNorm) || supNorm.includes(mNorm)));
      });
    }
    if (targetIdx < 0) {
      targetIdx = merged.findIndex((m) => m.type === 'TEXT' && FILE_EXTENSION_REGEX.test(m.title));
    }
    if (targetIdx < 0 && merged.length === 1 && merged[0].type === 'TEXT') {
      const only = norm(merged[0].title);
      if (!only.includes('material from book') && !only.includes('refer to')) targetIdx = 0;
    }

    if (targetIdx >= 0) {
      merged[targetIdx] = { title: merged[targetIdx].title, type: 'LINK', content: supLink.content };
    } else {
      merged.push(supLink);
    }
    existingUrls.add(urlKey);
  }
  return disambiguateDuplicateLinkTitles(merged);
}

function mergeParsedSpreadsheets(primary, supplement) {
  if (!primary?.rows?.length || !supplement?.rows?.length) return primary;
  if (!supplement.rows.some((r) => r.materials.some((m) => m.type === 'LINK'))) return primary;

  const remaining = [...supplement.rows];
  const takeMatch = (row) => {
    const s = norm(row.subject), l = norm(row.lectureName), d = norm(row.day);
    let idx = remaining.findIndex((x) => norm(x.subject) === s && norm(x.lectureName) === l && x.week === row.week && norm(x.day) === d);
    if (idx < 0) idx = remaining.findIndex((x) => norm(x.subject) === s && norm(x.lectureName) === l && x.week === row.week);
    if (idx < 0) idx = remaining.findIndex((x) => norm(x.subject) === s && norm(x.lectureName) === l);
    return idx >= 0 ? remaining.splice(idx, 1)[0] : null;
  };

  return {
    ...primary,
    rows: primary.rows.map((row) => {
      const sup = takeMatch(row);
      if (!sup) return row;
      const supLinks = sup.materials.filter((m) => m.type === 'LINK');
      if (supLinks.length === 0) return row;
      return { ...row, materials: mergeRowMaterials(row.materials, supLinks) };
    })
  };
}

// ---- Parse Arbitrary File Bytes (.xlsx / .ods / .zip / .html / .xls / .csv) ----

async function loadSheetJsFallback() {
  if (window.XLSX) return window.XLSX;
  await new Promise((resolve, reject) => {
    const s = document.createElement('script');
    s.src = 'https://cdn.jsdelivr.net/npm/xlsx@0.18.5/dist/xlsx.full.min.js';
    s.async = true;
    s.onload = () => resolve();
    s.onerror = () => reject(new Error('Old binary .xls parser requires internet once. Save as .xlsx or .csv for 100% offline import.'));
    document.head.appendChild(s);
  });
  return window.XLSX;
}

export async function parseSpreadsheetBytes(bytes, fileName = '') {
  if (!bytes || bytes.length === 0) throw new Error('The selected file is empty.');
  const lower = String(fileName || '').toLowerCase();

  // 1. ZIP-based (.xlsx, .ods, Google Sheets HTML .zip) — parsed natively 100% offline!
  if (isZipBytes(bytes)) {
    const grid = await parseZipSpreadsheet(bytes);
    return mapGridToLectures(grid);
  }

  // 2. Legacy binary OLE2 .xls — fallback to SheetJS
  const isOle2 = bytes.length >= 8 &&
    bytes[0] === 0xD0 && bytes[1] === 0xCF && bytes[2] === 0x11 && bytes[3] === 0xE0;
  if (isOle2) {
    const XLSX = await loadSheetJsFallback();
    const wb = XLSX.read(bytes, { type: 'array' });
    const grids = wb.SheetNames.map((name) => {
      const ws = wb.Sheets[name];
      const aoa = XLSX.utils.sheet_to_json(ws, { header: 1, defval: '' });
      return aoa.map((row) => row.map((v) => makeCell(v)));
    });
    return mapGridToLectures(pickBestGrid(grids));
  }

  // 3. Text / HTML / CSV
  const text = decodeTextSafely(bytes);
  if (lower.endsWith('.html') || lower.endsWith('.htm') || looksLikeHtmlSpreadsheet(text)) {
    const grids = parseHtmlTables(text);
    return mapGridToLectures(pickBestGrid(grids));
  }

  return mapGridToLectures(parseCsvMatrix(text));
}

export async function parseSpreadsheetFile(file) {
  const buf = await file.arrayBuffer();
  return parseSpreadsheetBytes(new Uint8Array(buf), file.name || '');
}

// ---- Google Sheets & Drive Live Sync (Full Hyperlink Fidelity + Smart Chips + CORS-Safe) ----

export function resolveGoogleSheetCandidates(rawUrl) {
  const trimmed = String(rawUrl || '').trim();
  if (!trimmed) throw new Error('Please paste a Google Sheets or Google Drive link.');

  const withScheme = /^https?:\/\//i.test(trimmed) ? trimmed : `https://${trimmed}`;
  let u;
  try {
    u = new URL(withScheme);
  } catch {
    throw new Error('That does not look like a valid Google Sheets or Google Drive URL.');
  }

  const host = u.hostname.toLowerCase();
  const allowedHosts = new Set(['docs.google.com', 'sheets.google.com', 'drive.google.com', 'drive.usercontent.google.com']);
  if (!allowedHosts.has(host)) {
    throw new Error('Only Google Sheets (docs.google.com) and Google Drive (drive.google.com) share links are supported.');
  }

  const gid = u.searchParams.get('gid') || ((u.hash || '').match(/(?:^|[#&])gid=(\d+)/)?.[1] || null);
  const path = u.pathname;

  // 1. Published Sheet (/spreadsheets/d/e/{PUB_ID}/pub...)
  const pubMatch = path.match(/\/spreadsheets\/(?:u\/\d+\/)?d\/e\/([A-Za-z0-9_-]{10,160})/);
  if (host === 'docs.google.com' && pubMatch) {
    const pubId = pubMatch[1];
    const gidParams = gid ? `&gid=${gid}&single=true` : '';
    const htmlUrl = gid
      ? `https://docs.google.com/spreadsheets/d/e/${pubId}/pubhtml?gid=${gid}&single=true`
      : `https://docs.google.com/spreadsheets/d/e/${pubId}/pubhtml`;
    const xlsxUrl = `https://docs.google.com/spreadsheets/d/e/${pubId}/pub?output=xlsx${gidParams}`;
    const csvUrl = `https://docs.google.com/spreadsheets/d/e/${pubId}/pub?output=csv${gidParams}`;
    return {
      type: 'PUBLISHED',
      spreadsheetId: null,
      gid,
      candidates: [
        { url: htmlUrl, fileName: 'Google_Sheet.html', kind: 'html' },
        { url: xlsxUrl, fileName: 'Google_Sheet.xlsx', kind: 'xlsx' },
        { url: csvUrl, fileName: 'Google_Sheet.csv', kind: 'csv' }
      ]
    };
  }

  // 2. Standard Google Sheet (/spreadsheets/d/{FILE_ID}/edit...)
  const sheetMatch = path.match(/\/spreadsheets\/(?:u\/\d+\/)?d\/([A-Za-z0-9_-]{10,160})/);
  if ((host === 'docs.google.com' || host === 'sheets.google.com') && sheetMatch) {
    const fileId = sheetMatch[1];
    const gidParam = gid ? `&gid=${gid}` : '';
    const htmlViewUrl = gid
      ? `https://docs.google.com/spreadsheets/d/${fileId}/htmlview/sheet?gid=${gid}`
      : `https://docs.google.com/spreadsheets/d/${fileId}/htmlview`;
    const zipUrl = `https://docs.google.com/spreadsheets/d/${fileId}/export?format=zip`;
    const xlsxUrl = `https://docs.google.com/spreadsheets/d/${fileId}/export?format=xlsx${gidParam}`;
    const csvUrl = `https://docs.google.com/spreadsheets/d/${fileId}/gviz/tq?tqx=out:csv&headers=0${gidParam}`;
    const candidates = gid
      ? [
          { url: htmlViewUrl, fileName: 'Google_Sheet.html', kind: 'html' },
          { url: xlsxUrl, fileName: 'Google_Sheet.xlsx', kind: 'xlsx' },
          { url: zipUrl, fileName: 'Google_Sheet.zip', kind: 'zip' },
          { url: csvUrl, fileName: 'Google_Sheet.csv', kind: 'csv' }
        ]
      : [
          { url: htmlViewUrl, fileName: 'Google_Sheet.html', kind: 'html' },
          { url: zipUrl, fileName: 'Google_Sheet.zip', kind: 'zip' },
          { url: xlsxUrl, fileName: 'Google_Sheet.xlsx', kind: 'xlsx' },
          { url: csvUrl, fileName: 'Google_Sheet.csv', kind: 'csv' }
        ];
    return { type: 'SHEET', spreadsheetId: fileId, gid: gid || '0', candidates };
  }

  // 3. Google Drive uploaded file (/file/d/{ID} or ?id={ID})
  const driveId = path.match(/\/file\/(?:u\/\d+\/)?d\/([A-Za-z0-9_-]{10,160})/)?.[1] ||
    u.searchParams.get('id');
  if (driveId) {
    return {
      type: 'DRIVE_FILE',
      spreadsheetId: null,
      gid: null,
      candidates: [
        { url: `https://drive.usercontent.google.com/download?id=${driveId}&export=download&confirm=t`, fileName: 'Drive_Sheet.xlsx', kind: 'xlsx' },
        { url: `https://drive.google.com/uc?export=download&id=${driveId}`, fileName: 'Drive_Sheet.xlsx', kind: 'xlsx' }
      ]
    };
  }

  throw new Error('Could not find a Google Sheet or Drive file ID in that link.');
}

async function fetchBytesWithTimeout(url, timeoutMs = 14000) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetch(url, { mode: 'cors', signal: controller.signal });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const buf = await res.arrayBuffer();
    return new Uint8Array(buf);
  } finally {
    clearTimeout(timer);
  }
}

// Fetch a public Google Docs/Drive export URL, trying direct CORS first then public CORS relays
// so iOS Safari on GitHub Pages can download full HTML/XLSX exports WITH ALL HYPERLINKS!
async function fetchPublicGoogleExportBytes(targetUrl, kind) {
  const attempts = [
    targetUrl,
    `https://corsproxy.io/?url=${encodeURIComponent(targetUrl)}`,
    `https://api.allorigins.win/raw?url=${encodeURIComponent(targetUrl)}`,
    `https://api.codetabs.com/v1/proxy?quest=${encodeURIComponent(targetUrl)}`
  ];

  let lastErr = null;
  for (const url of attempts) {
    try {
      const bytes = await fetchBytesWithTimeout(url, 13000);
      if (!bytes || bytes.length < 32) continue;

      if (kind === 'xlsx' || kind === 'zip') {
        if (isZipBytes(bytes)) return bytes;
        const headText = decodeTextSafely(bytes.subarray(0, Math.min(bytes.length, 4096)));
        if (looksLikeGoogleLoginHtml(headText)) {
          throw new Error('This Google Sheet is private. In Google Sheets, tap Share → Anyone with the link (Viewer), then sync again.');
        }
        continue;
      }

      const text = decodeTextSafely(bytes);
      if (looksLikeGoogleLoginHtml(text)) {
        throw new Error('This Google Sheet is private. In Google Sheets, tap Share → Anyone with the link (Viewer), then sync again.');
      }
      if (kind === 'html') {
        if (looksLikeHtmlSpreadsheet(text)) return bytes;
        continue;
      }
      if (kind === 'csv') {
        if (!text.trim().toLowerCase().startsWith('<!doctype') && !text.trim().toLowerCase().startsWith('<html')) {
          return bytes;
        }
      }
    } catch (err) {
      if (err && /private/i.test(err.message || '')) throw err;
      lastErr = err;
    }
  }
  throw lastErr || new Error('Could not reach Google Sheets export.');
}

// Last-resort JSONP fallback with headers=0 (never smashes top banners into column labels!)
function fetchGoogleSheetViaJsonp(spreadsheetId, gid) {
  return new Promise((resolve, reject) => {
    const cbName = `__btGviz_${Date.now()}_${Math.floor(Math.random() * 10000)}`;
    const timeout = setTimeout(() => {
      cleanup();
      reject(new Error('Timed out reaching Google Sheets. Make sure the sheet is shared as "Anyone with the link → Viewer".'));
    }, 15000);

    const script = document.createElement('script');
    function cleanup() {
      clearTimeout(timeout);
      delete window[cbName];
      if (script.parentNode) script.parentNode.removeChild(script);
    }

    window[cbName] = (response) => {
      cleanup();
      if (!response || response.status === 'error' || !response.table) {
        reject(new Error('Could not read Google Sheet. Verify it is shared as "Anyone with the link → Viewer".'));
        return;
      }
      const rows = response.table.rows || [];
      const grid = rows.map((r) =>
        (r.c || []).map((cell) => {
          if (!cell) return makeCell('');
          if (cell.f != null && String(cell.f).trim() !== '') return makeCell(cell.f);
          if (cell.v != null) return makeCell(cell.v);
          return makeCell('');
        })
      );
      resolve(grid);
    };

    script.onerror = () => {
      cleanup();
      reject(new Error('Could not connect to Google Sheets. Check your internet and sharing permissions.'));
    };

    script.src = `https://docs.google.com/spreadsheets/d/${encodeURIComponent(spreadsheetId)}/gviz/tq?gid=${encodeURIComponent(gid || '0')}&headers=0&tqx=responseHandler:${cbName}`;
    document.head.appendChild(script);
  });
}

export async function fetchGoogleSheetParsed(sheetUrl) {
  const resolved = resolveGoogleSheetCandidates(sheetUrl);
  let bestPlain = null;
  let firstError = null;

  const hasHyperlinks = (parsed) => parsed.rows.some((r) => r.materials.some((m) => m.type === 'LINK'));
  const needsSupplement = (parsed) => parsed.rows.some((r) => r.materials.some((m) => m.type === 'TEXT'));

  for (let i = 0; i < resolved.candidates.length; i++) {
    const cand = resolved.candidates[i];
    if (cand.kind === 'csv' && bestPlain) return bestPlain;

    try {
      const bytes = await fetchPublicGoogleExportBytes(cand.url, cand.kind);
      let parsed = await parseSpreadsheetBytes(bytes, cand.fileName);

      // Just like Android: when HTML/ZIP parsed and unlinked TEXT items remain (e.g. Drive PDF Smart Chips),
      // also fetch the XLSX export and merge its OOXML <hyperlink> URLs into the HTML result!
      if ((cand.kind === 'html' || cand.kind === 'zip') && needsSupplement(parsed)) {
        const xlsxCand = resolved.candidates.slice(i + 1).find((c) => c.kind === 'xlsx');
        if (xlsxCand) {
          try {
            const xlsxBytes = await fetchPublicGoogleExportBytes(xlsxCand.url, 'xlsx');
            const xlsxParsed = await parseSpreadsheetBytes(xlsxBytes, xlsxCand.fileName);
            parsed = mergeParsedSpreadsheets(parsed, xlsxParsed);
          } catch {
            // Keep HTML result if XLSX supplement fails
          }
        }
      }

      if (hasHyperlinks(parsed) || i === resolved.candidates.length - 1) {
        return parsed;
      }
      if (!bestPlain) bestPlain = parsed;
    } catch (err) {
      if (!firstError) firstError = err;
      if (err && /private/i.test(err.message || '')) throw err;
    }
  }

  if (bestPlain) return bestPlain;

  // Final fallback for standard sheets: JSONP with headers=0
  if (resolved.spreadsheetId) {
    const grid = await fetchGoogleSheetViaJsonp(resolved.spreadsheetId, resolved.gid);
    return mapGridToLectures(grid);
  }

  throw firstError || new Error('Unable to sync this Google Sheet.');
}

// ---- Reconcile Imported Rows into IndexedDB ----
// Preserves personal notes, study statuses, high-yield flags, and user-added materials!

export async function commitParsedSpreadsheet(parsed, isDriveSync = false) {
  const state = await loadAllData();
  const subjectByNorm = new Map(state.subjects.map((s) => [norm(s.name), s]));
  const subjectIdToNorm = new Map(state.subjects.map((s) => [s.id, norm(s.name)]));
  let nextSortOrder = state.subjects.reduce((m, s) => Math.max(m, s.sortOrder || 0), -1) + 1;
  let colorCursor = state.subjects.length;
  let createdSubjects = 0;

  async function getOrCreateSubject(rawName) {
    const clean = rawName.trim();
    const key = norm(clean);
    if (subjectByNorm.has(key)) return subjectByNorm.get(key);
    const colorIndex = colorCursor % 8;
    const sortOrder = nextSortOrder;
    const id = await addSubject({ name: clean, colorIndex, sortOrder });
    const created = { id, name: clean, colorIndex, sortOrder, createdAt: Date.now() };
    subjectByNorm.set(key, created);
    subjectIdToNorm.set(id, key);
    colorCursor++;
    nextSortOrder++;
    createdSubjects++;
    return created;
  }

  const lectureKey = (sNorm, lNorm, week, dNorm) => `${sNorm}||${lNorm}||w${week}||${dNorm}`;
  const unclaimed = new Map(state.lectures.map((l) => [l.id, l]));
  const lecturesToUpdate = [];
  const materialsToUpdate = [];
  const materialIdsToDelete = [];
  let importedLectures = 0;
  let updatedLectures = 0;
  let importedMaterials = 0;
  let updatedMaterials = 0;
  let skippedDuplicates = 0;

  const matsByLecture = new Map();
  for (const m of state.materials) {
    if (m.lectureId != null) {
      if (!matsByLecture.has(m.lectureId)) matsByLecture.set(m.lectureId, []);
      matsByLecture.get(m.lectureId).push(m);
    }
  }

  for (const row of parsed.rows) {
    const subj = await getOrCreateSubject(row.subject);
    const rowSubjNorm = norm(subj.name);
    const rowLecNorm = norm(row.lectureName);
    const rowDayNorm = norm(row.day);
    const exactKey = lectureKey(rowSubjNorm, rowLecNorm, row.week, rowDayNorm);

    let matched = null;
    for (const lec of unclaimed.values()) {
      const sNorm = subjectIdToNorm.get(lec.subjectId) || '';
      if (lectureKey(sNorm, norm(lec.name), lec.week, norm(lec.day)) === exactKey) {
        matched = lec;
        break;
      }
    }
    if (!matched && isDriveSync) {
      for (const lec of unclaimed.values()) {
        if ((subjectIdToNorm.get(lec.subjectId) || '') === rowSubjNorm && norm(lec.name) === rowLecNorm) {
          matched = lec;
          break;
        }
      }
    }
    if (!matched && isDriveSync && row.rowIndex > 0) {
      for (const lec of unclaimed.values()) {
        if (lec.driveRowIndex === row.rowIndex) {
          matched = lec;
          break;
        }
      }
    }

    if (matched) {
      unclaimed.delete(matched.id);
      if (isDriveSync) {
        const changed = matched.subjectId !== subj.id ||
          matched.name !== row.lectureName ||
          matched.week !== row.week ||
          matched.day !== row.day ||
          matched.type !== row.type;

        if (changed || matched.driveRowIndex !== row.rowIndex) {
          lecturesToUpdate.push({
            ...matched,
            subjectId: subj.id,
            name: row.lectureName,
            week: row.week,
            day: row.day,
            type: row.type,
            status: matched.status,
            notes: matched.notes,
            isFlagged: Boolean(matched.isFlagged),
            driveRowIndex: row.rowIndex,
            updatedAt: changed ? Date.now() : matched.updatedAt
          });
          if (changed) updatedLectures++;
          else skippedDuplicates++;
        } else {
          skippedDuplicates++;
        }

        // Reconcile Drive-sourced materials without touching user-added materials
        const lecMats = matsByLecture.get(matched.id) || [];
        const userMats = lecMats.filter((m) => !m.isSyncedFromDrive);
        const driveMats = lecMats.filter((m) => m.isSyncedFromDrive);
        const incoming = row.materials || [];
        const usedIncoming = new Set();

        for (const um of userMats) {
          if (um.subjectId !== subj.id) {
            materialsToUpdate.push({ ...um, subjectId: subj.id });
          }
          const dupIdx = incoming.findIndex((inc, idx) =>
            !usedIncoming.has(idx) && norm(inc.content) === norm(um.content) && inc.type === um.type
          );
          if (dupIdx >= 0) usedIncoming.add(dupIdx);
        }

        const unmatchedDrive = [];
        for (const dm of driveMats) {
          const exactIdx = incoming.findIndex((inc, idx) =>
            !usedIncoming.has(idx) &&
            inc.type === dm.type &&
            norm(inc.title) === norm(dm.title) &&
            norm(inc.content) === norm(dm.content)
          );
          if (exactIdx >= 0) {
            usedIncoming.add(exactIdx);
            if (dm.subjectId !== subj.id) {
              materialsToUpdate.push({ ...dm, subjectId: subj.id });
            }
          } else {
            unmatchedDrive.push(dm);
          }
        }

        const remainingIncoming = incoming.filter((_, idx) => !usedIncoming.has(idx));
        for (const dm of unmatchedDrive) {
          if (remainingIncoming.length > 0) {
            const rep = remainingIncoming.shift();
            materialsToUpdate.push({
              ...dm,
              subjectId: subj.id,
              title: rep.title,
              type: rep.type,
              content: rep.content,
              isSyncedFromDrive: true
            });
            updatedMaterials++;
          } else {
            materialIdsToDelete.push(dm.id);
            updatedMaterials++;
          }
        }

        for (const newMat of remainingIncoming) {
          await addMaterial({
            subjectId: subj.id,
            lectureId: matched.id,
            title: newMat.title,
            type: newMat.type,
            content: newMat.content,
            isSyncedFromDrive: true
          });
          importedMaterials++;
        }
      } else {
        skippedDuplicates++;
        const existingMats = matsByLecture.get(matched.id) || [];
        for (const inc of row.materials || []) {
          const exists = existingMats.some((m) =>
            m.type === inc.type && (norm(m.content) === norm(inc.content) || norm(m.title) === norm(inc.title))
          );
          if (!exists) {
            await addMaterial({
              subjectId: matched.subjectId,
              lectureId: matched.id,
              title: inc.title,
              type: inc.type,
              content: inc.content,
              isSyncedFromDrive: false
            });
            importedMaterials++;
          }
        }
      }
    } else {
      const newLecId = await addLecture({
        subjectId: subj.id,
        name: row.lectureName,
        week: row.week,
        day: row.day,
        type: row.type,
        status: 'NOT_STUDIED',
        notes: '',
        isFlagged: false,
        driveRowIndex: isDriveSync ? row.rowIndex : null
      });
      importedLectures++;
      for (const mat of row.materials || []) {
        await addMaterial({
          subjectId: subj.id,
          lectureId: newLecId,
          title: mat.title,
          type: mat.type,
          content: mat.content,
          isSyncedFromDrive: isDriveSync
        });
        importedMaterials++;
      }
    }
  }

  if (lecturesToUpdate.length > 0) await updateLecturesBatch(lecturesToUpdate);
  if (materialsToUpdate.length > 0) await updateMaterialsBatch(materialsToUpdate);
  if (materialIdsToDelete.length > 0) await deleteMaterialsByIds(materialIdsToDelete);

  return {
    importedLectures,
    updatedLectures,
    importedMaterials,
    updatedMaterials,
    skippedDuplicates,
    createdSubjects,
    skippedInvalidRows: parsed.skippedInvalidRows || 0
  };
}
