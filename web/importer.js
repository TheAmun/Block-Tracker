// Spreadsheet (.csv, .xlsx, .xls, .ods) & CORS-safe Google Sheets Sync Importer
// Mirrors Android Block Tracker's multi-link, comma vs '+', PDF link detection, and Drive edit reconciliation.

import {
  addLecture,
  addMaterial,
  addSubject,
  deleteMaterialsByIds,
  loadAllData,
  updateLecturesBatch,
  updateMaterialsBatch
} from './db.js';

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

// Parse RFC-4180 CSV cleanly (supports quoted commas, newlines, UTF-8/Arabic)
export function parseCsvMatrix(text) {
  const rows = [];
  let row = [];
  let cell = '';
  let inQuotes = false;
  const clean = text.replace(/^\uFEFF/, '');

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
    } else {
      if (ch === '"') {
        inQuotes = true;
      } else if (ch === ',') {
        row.push(cell);
        cell = '';
      } else if (ch === '\r') {
        if (clean[i + 1] === '\n') i++;
        row.push(cell);
        rows.push(row);
        row = [];
        cell = '';
      } else if (ch === '\n') {
        row.push(cell);
        rows.push(row);
        row = [];
        cell = '';
      } else {
        cell += ch;
      }
    }
  }
  if (cell.length > 0 || row.length > 0) {
    row.push(cell);
    rows.push(row);
  }
  return rows;
}

// Extract materials from a cell (comma stays part of same item, '+' or newline or extra hyperlinks split separate items)
export function parseMaterialsCell(rawText, embeddedLinks = []) {
  const text = String(rawText || '').trim();
  const isTbd = /^(tbd|n\/a|none|-|—|--|pending|soon)$/i.test(text);
  if ((!text || isTbd) && embeddedLinks.length === 0) return [];

  const results = [];
  const seenUrls = new Set();

  // If explicit embedded hyperlinks exist (from XLSX or HTML), attach each one cleanly
  if (embeddedLinks.length > 0) {
    for (const lnk of embeddedLinks) {
      const valid = normalizeUrl(lnk.url);
      if (!valid || seenUrls.has(norm(valid))) continue;
      seenUrls.add(norm(valid));
      const label = (lnk.title || '').trim() || fallbackLinkTitle(valid);
      results.push({ type: 'LINK', title: label, content: valid });
    }
  }

  // Split text on '+' or newlines (commas stay inside the same material item!)
  const segments = text.split(/\s*\+\s*|\r?\n/).map((s) => s.trim()).filter(Boolean);
  for (const seg of segments) {
    if (/^(tbd|n\/a|none|-|—|--)$/i.test(seg)) continue;
    const urlsInSeg = seg.match(/https?:\/\/[^\s<>()]+/gi) || [];
    if (urlsInSeg.length > 0) {
      const titleWithoutUrl = seg.replace(/https?:\/\/[^\s<>()]+/gi, '').replace(/^[:\-\s]+|[:\-\s]+$/g, '').trim();
      for (const rawUrl of urlsInSeg) {
        const cleanedUrl = rawUrl.replace(/[.,;]+$/, '');
        const valid = normalizeUrl(cleanedUrl);
        if (!valid || seenUrls.has(norm(valid))) continue;
        seenUrls.add(norm(valid));
        results.push({
          type: 'LINK',
          title: titleWithoutUrl || fallbackLinkTitle(valid),
          content: valid
        });
      }
    } else if (embeddedLinks.length === 0) {
      // Plain text reference (unless covered by an embedded link)
      results.push({
        type: 'TEXT',
        title: seg.length > 60 ? `${seg.slice(0, 57)}…` : seg,
        content: seg
      });
    }
  }

  return results;
}

function fallbackLinkTitle(url) {
  try {
    const u = new URL(url);
    const lastSeg = decodeURIComponent(u.pathname.split('/').filter(Boolean).pop() || '');
    if (lastSeg && lastSeg.length <= 60 && lastSeg.toLowerCase() !== 'view') return lastSeg;
    if (/drive\.google\.com/i.test(u.hostname)) return 'Google Drive Material';
    return u.hostname.replace(/^www\./, '');
  } catch {
    return 'Study Link';
  }
}

function detectHeaderMapping(matrix) {
  const weekSyns = ['week', 'wk', 'w', 'الأسبوع', 'اسبوع'];
  const daySyns = ['day', 'date', 'اليوم'];
  const subjSyns = ['subject', 'course', 'department', 'dept', 'module', 'discipline', 'المادة', 'الماده'];
  const lecSyns = ['lecture name', 'lecture', 'topic', 'title', 'session', 'name', 'المحاضرة', 'اسم المحاضرة'];
  const typeSyns = ['type', 'session type', 'category', 'kind', 'النوع'];
  const matSyns = ['material', 'materials', 'link', 'links', 'slides', 'pdf', 'resource', 'resources', 'ملف', 'الملفات'];

  for (let r = 0; r < Math.min(matrix.length, 30); r++) {
    const row = matrix[r].map((c) => norm(c));
    let weekCol = -1, dayCol = -1, subjCol = -1, lecCol = -1, typeCol = -1, matCol = -1;

    row.forEach((cell, idx) => {
      if (!cell) return;
      if (weekCol < 0 && weekSyns.some((s) => cell === s || cell.startsWith(s + ' '))) weekCol = idx;
      if (dayCol < 0 && daySyns.some((s) => cell === s || cell.startsWith(s + ' '))) dayCol = idx;
      if (subjCol < 0 && subjSyns.some((s) => cell === s || cell.includes(s))) subjCol = idx;
      if (lecCol < 0 && lecSyns.some((s) => cell === s || cell.includes(s))) lecCol = idx;
      if (typeCol < 0 && typeSyns.some((s) => cell === s)) typeCol = idx;
      if (matCol < 0 && matSyns.some((s) => cell === s || cell.includes(s))) matCol = idx;
    });

    if (subjCol >= 0 && lecCol >= 0) {
      return { headerRow: r, weekCol, dayCol, subjCol, lecCol, typeCol, matCol };
    }
  }
  return null;
}

export function extractRowsFromMatrix(matrix, linksByRowCol = {}) {
  const map = detectHeaderMapping(matrix);
  if (!map) {
    throw new Error('Could not find Subject and Lecture Name columns in this sheet.');
  }

  const parsedRows = [];
  let lastWeek = 1;
  let lastDay = '';
  let skippedInvalidRows = 0;

  for (let r = map.headerRow + 1; r < matrix.length; r++) {
    const row = matrix[r] || [];
    const rawSubj = String(row[map.subjCol] || '').trim();
    const rawLec = String(row[map.lecCol] || '').trim();

    if (!rawSubj && !rawLec) continue;
    if (!rawSubj || !rawLec) {
      skippedInvalidRows++;
      continue;
    }

    // Carry-forward merged week/day cells
    const rawWeek = map.weekCol >= 0 ? String(row[map.weekCol] || '').trim() : '';
    const weekMatch = rawWeek.match(/\d+/);
    if (weekMatch) {
      lastWeek = Math.max(1, Math.min(52, parseInt(weekMatch[0], 10)));
    }

    const rawDay = map.dayCol >= 0 ? String(row[map.dayCol] || '').trim() : '';
    if (rawDay) lastDay = rawDay;

    const rawType = map.typeCol >= 0 ? String(row[map.typeCol] || '').trim() : '';
    const isLab = /\b(lab|practical|tutorial|clinical|workshop|معمل|عملي)\b/i.test(rawType) ||
      /\b(lab|practical)\b/i.test(rawLec);

    const rawMat = map.matCol >= 0 ? String(row[map.matCol] || '').trim() : '';
    const cellLinks = map.matCol >= 0 ? (linksByRowCol[`${r}:${map.matCol}`] || []) : [];
    const materials = parseMaterialsCell(rawMat, cellLinks);

    parsedRows.push({
      rowIndex: r + 1,
      week: lastWeek,
      day: lastDay,
      subject: rawSubj,
      lectureName: rawLec,
      type: isLab ? 'LAB' : 'LECTURE',
      materials
    });
  }

  return { rows: parsedRows, skippedInvalidRows };
}

// Dynamically load SheetJS on demand when user imports .xlsx/.xls/.ods
async function loadSheetJsIfNeeded() {
  if (window.XLSX) return window.XLSX;
  await new Promise((resolve, reject) => {
    const s = document.createElement('script');
    s.src = 'https://cdn.jsdelivr.net/npm/xlsx@0.18.5/dist/xlsx.full.min.js';
    s.async = true;
    s.onload = () => resolve();
    s.onerror = () => reject(new Error('Excel parser requires internet once. You can also export as CSV for 100% offline import.'));
    document.head.appendChild(s);
  });
  return window.XLSX;
}

export async function parseSpreadsheetFile(file) {
  const lower = (file.name || '').toLowerCase();
  if (lower.endsWith('.csv') || lower.endsWith('.txt')) {
    const text = await file.text();
    const matrix = parseCsvMatrix(text);
    return extractRowsFromMatrix(matrix);
  }

  const XLSX = await loadSheetJsIfNeeded();
  const buf = await file.arrayBuffer();
  const wb = XLSX.read(buf, { type: 'array', cellHTML: true });
  const sheetName = wb.SheetNames[0];
  const ws = wb.Sheets[sheetName];
  const matrix = XLSX.utils.sheet_to_json(ws, { header: 1, defval: '' });

  // Extract cell-level hyperlinks from XLSX cells (ws[addr].l.Target)
  const linksByRowCol = {};
  const range = XLSX.utils.decode_range(ws['!ref'] || 'A1');
  for (let r = range.s.r; r <= range.e.r; r++) {
    for (let c = range.s.c; c <= range.e.c; c++) {
      const addr = XLSX.utils.encode_cell({ r, c });
      const cell = ws[addr];
      if (!cell) continue;
      const links = [];
      if (cell.l && cell.l.Target) {
        links.push({ title: String(cell.w || cell.v || '').trim(), url: cell.l.Target });
      }
      if (links.length > 0) {
        linksByRowCol[`${r}:${c}`] = links;
      }
    }
  }

  return extractRowsFromMatrix(matrix, linksByRowCol);
}

// ---- Google Sheets Browser / iOS Safari CORS-Free Sync ----

export function parseGoogleSheetUrl(rawUrl) {
  const url = String(rawUrl || '').trim();
  const idMatch = url.match(/\/spreadsheets\/d\/([a-zA-Z0-9-_]+)/) ||
    url.match(/\/file\/d\/([a-zA-Z0-9-_]+)/) ||
    url.match(/[?&]id=([a-zA-Z0-9-_]+)/);
  if (!idMatch) {
    throw new Error('Please paste a valid Google Sheets link (shared as "Anyone with the link → Viewer").');
  }
  const gidMatch = url.match(/[?#&]gid=(\d+)/);
  return {
    spreadsheetId: idMatch[1],
    gid: gidMatch ? gidMatch[1] : '0'
  };
}

// Fetch Google Sheet via JSONP Visualization API (completely bypasses CORS on iOS Safari!)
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
      const cols = response.table.cols || [];
      const rows = response.table.rows || [];
      const matrix = [];

      // If GViz parsed a header row into col labels, include it as row 0
      const colLabels = cols.map((c) => (c.label || '').trim());
      if (colLabels.some(Boolean)) {
        matrix.push(colLabels);
      }
      for (const r of rows) {
        const vals = (r.c || []).map((cell) => {
          if (!cell) return '';
          if (cell.f != null && String(cell.f).trim() !== '') return String(cell.f);
          if (cell.v != null) return String(cell.v);
          return '';
        });
        matrix.push(vals);
      }
      resolve(matrix);
    };

    script.onerror = () => {
      cleanup();
      reject(new Error('Could not connect to Google Sheets. Check your internet and sharing permissions.'));
    };

    script.src = `https://docs.google.com/spreadsheets/d/${encodeURIComponent(spreadsheetId)}/gviz/tq?gid=${encodeURIComponent(gid)}&tqx=responseHandler:${cbName}`;
    document.head.appendChild(script);
  });
}

export async function fetchGoogleSheetParsed(sheetUrl) {
  const { spreadsheetId, gid } = parseGoogleSheetUrl(sheetUrl);

  // Strategy 1: Direct CSV export (if CORS allows)
  try {
    const csvUrl = `https://docs.google.com/spreadsheets/d/${encodeURIComponent(spreadsheetId)}/gviz/tq?tqx=out:csv&gid=${encodeURIComponent(gid)}`;
    const res = await fetch(csvUrl, { mode: 'cors' });
    if (res.ok) {
      const text = await res.text();
      if (text && !text.trim().startsWith('<!DOCTYPE')) {
        return extractRowsFromMatrix(parseCsvMatrix(text));
      }
    }
  } catch {
    // Fall through to CORS-free JSONP
  }

  // Strategy 2: JSONP GViz (works reliably in iOS Safari even with strict CORS!)
  const matrix = await fetchGoogleSheetViaJsonp(spreadsheetId, gid);
  return extractRowsFromMatrix(matrix);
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

    // Match existing lecture (exact -> same subject+name -> same driveRowIndex)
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

        // Keep user materials untouched (only update subjectId if moved)
        for (const um of userMats) {
          if (um.subjectId !== subj.id) {
            materialsToUpdate.push({ ...um, subjectId: subj.id });
          }
          const dupIdx = incoming.findIndex((inc, idx) =>
            !usedIncoming.has(idx) && norm(inc.content) === norm(um.content) && inc.type === um.type
          );
          if (dupIdx >= 0) usedIncoming.add(dupIdx);
        }

        // Match existing drive materials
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
        // Local re-import: add only new materials not already attached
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
