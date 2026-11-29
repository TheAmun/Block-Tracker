// Block Tracker iOS-Optimized PWA — Main Application Controller
// Built for offline IndexedDB persistence on iPhone/iPad Safari & Home Screen standalone mode.

import {
  DEFAULT_SETTINGS,
  deleteLecturesCascade,
  deleteMaterialsByIds,
  deleteSubjectsCascade,
  loadAllData,
  restoreFullBackupJson,
  saveSettings,
  updateLecture,
  updateLecturesBatch,
  updateSubjectsBatch
} from './db.js';
import { getStrings } from './i18n.js';
import {
  computeDaysUntilExam,
  computeSubjectStats,
  computeTodaysFocus,
  countFocusLogs,
  escapeHtml,
  formatExamDate,
  formatRelativeSync,
  getSubjectColor,
  icon
} from './icons.js';
import {
  commitParsedSpreadsheet,
  fetchGoogleSheetParsed,
  parseSpreadsheetFile
} from './importer.js';
import {
  showAddEditLectureModal,
  showAddMaterialModal,
  showBackupModal,
  showBulkMoveModal,
  showConfirmModal,
  showDriveSyncModal,
  showExamCountdownModal,
  showImportGuideModal,
  showImportResultModal,
  showMaterialViewerModal,
  showSubjectModal,
  wireModalBackdropDismiss
} from './modals.js';

// ---- Application State ----
const state = {
  subjects: [],
  lectures: [],
  materials: [],
  settings: { ...DEFAULT_SETTINGS },

  activeTab: 'HOME', // HOME | SUBJECTS | PROGRESS | MATERIAL
  selectedSubjectId: null,
  selectedLectureId: null,

  // Subject Detail UI state
  flaggedOnlyInSubject: false,

  // Material Tab UI state
  materialFilterSubjectId: null,
  materialFilterType: 'ALL',

  // Mass-selection state
  selectionMode: false,
  selectedIds: new Set(),

  // Search overlay
  searchOpen: false,
  searchQuery: '',

  // Sync / Import flags
  isSyncingDrive: false,
  isImportingFile: false,

  // Pomodoro state (wall-clock endTimestamp survives iOS screen lock/backgrounding!)
  pomo: {
    expanded: false,
    phase: 'FOCUS', // FOCUS | SHORT_BREAK | LONG_BREAK
    focusMinutes: 25,
    remainingSec: 25 * 60,
    running: false,
    endTimestamp: null,
    targetLectureId: null,
    sessionTag: ''
  }
};

let pomoInterval = null;
let notesSaveTimer = null;
let toastTimer = null;
let activeThumbUrls = [];
const darkMediaQuery = window.matchMedia('(prefers-color-scheme: dark)');

function revokeThumbUrls() {
  for (const url of activeThumbUrls) {
    try {
      URL.revokeObjectURL(url);
    } catch {
      // ignore
    }
  }
  activeThumbUrls = [];
}

function registerThumbUrl(blob) {
  if (!(blob instanceof Blob)) return null;
  const url = URL.createObjectURL(blob);
  activeThumbUrls.push(url);
  return url;
}

// ---- Helpers ----

function s() {
  return getStrings(state.settings.appLanguage);
}

function isDarkTheme() {
  if (state.settings.themeMode === 'DARK') return true;
  if (state.settings.themeMode === 'LIGHT') return false;
  return darkMediaQuery.matches;
}

function applyThemeAndLocale() {
  const dark = isDarkTheme();
  const str = s();
  document.documentElement.setAttribute('data-theme', dark ? 'dark' : 'light');
  document.documentElement.setAttribute('lang', str.lang);
  document.documentElement.setAttribute('dir', str.dir);
  const metaTheme = document.getElementById('meta-theme-color');
  if (metaTheme) metaTheme.setAttribute('content', dark ? '#0E1415' : '#F6F9F8');
}

function isIosSafariBrowser() {
  const ua = navigator.userAgent || '';
  const isIos = /iPad|iPhone|iPod/.test(ua) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
  const isStandalone = window.matchMedia('(display-mode: standalone)').matches || window.navigator.standalone === true;
  return isIos && !isStandalone;
}

function toast(msg) {
  const host = document.getElementById('toast-host');
  host.innerHTML = `<div class="toast">${escapeHtml(msg)}</div>`;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => {
    host.innerHTML = '';
  }, 3200);
}

function makeCtx() {
  return {
    s: s(),
    state,
    isDark: isDarkTheme(),
    toast,
    reload,
    syncDriveNow
  };
}

function subjectById(id) {
  return state.subjects.find((x) => x.id === id) || null;
}

function lectureById(id) {
  return state.lectures.find((x) => x.id === id) || null;
}

function clearSelection() {
  state.selectionMode = false;
  state.selectedIds.clear();
}

function navigateToTab(tab) {
  clearSelection();
  state.activeTab = tab;
  state.selectedSubjectId = null;
  state.selectedLectureId = null;
  state.flaggedOnlyInSubject = false;
  render();
  document.getElementById('main-content').scrollTop = 0;
}

function openSubjectDetail(subjectId) {
  clearSelection();
  state.selectedSubjectId = subjectId;
  state.selectedLectureId = null;
  state.flaggedOnlyInSubject = false;
  history.pushState({ view: 'subject', subjectId }, '');
  render();
  document.getElementById('main-content').scrollTop = 0;
}

function openLectureDetail(lectureId) {
  clearSelection();
  state.selectedLectureId = lectureId;
  history.pushState({ view: 'lecture', lectureId }, '');
  render();
  document.getElementById('main-content').scrollTop = 0;
}

function navigateBack() {
  clearSelection();
  if (state.selectedLectureId != null) {
    state.selectedLectureId = null;
  } else if (state.selectedSubjectId != null) {
    state.selectedSubjectId = null;
    state.flaggedOnlyInSubject = false;
  }
  render();
}

async function reload() {
  const data = await loadAllData();
  state.subjects = data.subjects;
  state.lectures = data.lectures;
  state.materials = data.materials;
  state.settings = data.settings;

  // Validate open detail views still exist
  if (state.selectedSubjectId != null && !subjectById(state.selectedSubjectId)) {
    state.selectedSubjectId = null;
  }
  if (state.selectedLectureId != null && !lectureById(state.selectedLectureId)) {
    state.selectedLectureId = null;
  }

  applyThemeAndLocale();
  render();
}

// ---- Pomodoro Engine (iOS Background-Safe) ----

function phaseDurationSec(phase) {
  if (phase === 'SHORT_BREAK') return 5 * 60;
  if (phase === 'LONG_BREAK') return 15 * 60;
  return state.pomo.focusMinutes * 60;
}

function formatClock(sec) {
  const safe = Math.max(0, Math.floor(sec));
  const m = String(Math.floor(safe / 60)).padStart(2, '0');
  const r = String(safe % 60).padStart(2, '0');
  return `${m}:${r}`;
}

function updatePomoDisplayInPlace() {
  document.querySelectorAll('[data-pomo-clock]').forEach((el) => {
    el.textContent = formatClock(state.pomo.remainingSec);
  });
}

async function logFocusToLecture(lectureId, elapsedMinutes, tag) {
  const lec = lectureById(lectureId);
  if (!lec) return;
  const mins = Math.max(1, elapsedMinutes);
  const now = new Date();
  const stamp = `${now.toLocaleDateString(undefined, { month: 'short', day: 'numeric' })} ${now.toLocaleTimeString(undefined, { hour: '2-digit', minute: '2-digit' })}`;
  const line = `[Pomodoro ${mins}m] ${stamp}${tag ? ` — ${tag}` : ''}`;
  const updatedNotes = lec.notes ? `${lec.notes.trimEnd()}\n${line}` : line;
  await updateLecture({ ...lec, notes: updatedNotes });
  toast(s().msgFocusLogged(mins, lec.name));
  await reload();
}

function stopPomoTick() {
  if (pomoInterval) {
    clearInterval(pomoInterval);
    pomoInterval = null;
  }
}

async function handlePomoCompletion(boundLectureId = null) {
  stopPomoTick();
  state.pomo.running = false;
  state.pomo.endTimestamp = null;
  state.pomo.remainingSec = 0;

  if (navigator.vibrate) navigator.vibrate([120, 60, 120]);

  if (state.pomo.phase === 'FOCUS') {
    const targetId = boundLectureId ?? state.pomo.targetLectureId;
    if (targetId != null) {
      await logFocusToLecture(targetId, state.pomo.focusMinutes, state.pomo.sessionTag.trim());
      state.pomo.sessionTag = '';
    } else {
      toast(`${s().pomodoroFocus} (${state.pomo.focusMinutes}m) ✓`);
    }
    state.pomo.phase = 'SHORT_BREAK';
    state.pomo.remainingSec = phaseDurationSec('SHORT_BREAK');
  } else {
    state.pomo.phase = 'FOCUS';
    state.pomo.remainingSec = phaseDurationSec('FOCUS');
    toast(`${s().pomodoroFocus} ready`);
  }
  render();
}

function syncPomoWallClock() {
  if (!state.pomo.running || !state.pomo.endTimestamp) return;
  const left = Math.ceil((state.pomo.endTimestamp - Date.now()) / 1000);
  if (left <= 0) {
    handlePomoCompletion(state.selectedLectureId);
  } else {
    state.pomo.remainingSec = left;
    updatePomoDisplayInPlace();
  }
}

function startPomo() {
  if (state.pomo.running) return;
  if (state.pomo.remainingSec <= 0) {
    state.pomo.remainingSec = phaseDurationSec(state.pomo.phase);
  }
  state.pomo.running = true;
  state.pomo.endTimestamp = Date.now() + state.pomo.remainingSec * 1000;
  stopPomoTick();
  pomoInterval = setInterval(syncPomoWallClock, 500);
  render();
}

function pausePomo() {
  if (!state.pomo.running) return;
  syncPomoWallClock();
  state.pomo.running = false;
  state.pomo.endTimestamp = null;
  stopPomoTick();
  render();
}

function resetPomo() {
  stopPomoTick();
  state.pomo.running = false;
  state.pomo.endTimestamp = null;
  state.pomo.remainingSec = phaseDurationSec(state.pomo.phase);
  render();
}

// ---- Google Sheets Sync ----

async function syncDriveNow(showFeedback = false) {
  const url = (state.settings.driveSheetUrl || '').trim();
  if (!url || state.isSyncingDrive) return;
  state.isSyncingDrive = true;
  render();
  let syncSummary = null;
  let hasChanges = false;
  try {
    const parsed = await fetchGoogleSheetParsed(url);
    syncSummary = await commitParsedSpreadsheet(parsed, true);
    await saveSettings({
      driveLastSyncMillis: Date.now(),
      driveLastSyncError: null
    });
    hasChanges = syncSummary.importedLectures > 0 || syncSummary.updatedLectures > 0 ||
      syncSummary.importedMaterials > 0 || syncSummary.updatedMaterials > 0;
  } catch (err) {
    await saveSettings({ driveLastSyncError: err.message || 'Sync failed' });
    if (showFeedback) toast(err.message || 'Sync failed');
  } finally {
    state.isSyncingDrive = false;
    await reload();
    if (syncSummary) {
      if (hasChanges && showFeedback) {
        showImportResultModal(makeCtx(), syncSummary);
      } else if (hasChanges) {
        toast(s().msgImportDone(syncSummary));
      } else if (showFeedback) {
        toast(s().msgDriveUpToDate);
      }
    }
  }
}

// ---- Sorting Helpers ----

function sortSubjectsList(list) {
  const mode = state.settings.subjectSort || 'CUSTOM';
  const copy = [...list];
  if (mode === 'NAME') {
    return copy.sort((a, b) => a.name.localeCompare(b.name));
  }
  if (mode === 'LEAST_DONE' || mode === 'MOST_DONE') {
    const pct = (sub) => computeSubjectStats(sub.id, state.lectures, state.materials).readiness;
    return copy.sort((a, b) => mode === 'LEAST_DONE' ? pct(a) - pct(b) : pct(b) - pct(a));
  }
  return copy.sort((a, b) => (a.sortOrder || 0) - (b.sortOrder || 0) || a.id - b.id);
}

function sortLecturesList(list) {
  const mode = state.settings.lectureSort || 'WEEK';
  const statusRank = { NOT_STUDIED: 0, STUDIED: 1, REVISED: 2 };
  const copy = [...list];
  if (mode === 'NAME') return copy.sort((a, b) => a.name.localeCompare(b.name));
  if (mode === 'LEAST_DONE') {
    return copy.sort((a, b) => (statusRank[a.status] - statusRank[b.status]) || a.week - b.week || a.id - b.id);
  }
  return copy.sort((a, b) => a.week - b.week || a.id - b.id);
}

// ---- Reusable Component Templates ----

function renderProgressBar(studiedPct, revisedPct, slim = false) {
  return `
    <div class="progress-track ${slim ? 'slim' : ''}">
      <div class="progress-fill-studied" style="width:${Math.min(100, studiedPct).toFixed(1)}%;"></div>
      <div class="progress-fill-revised" style="width:${Math.min(100, revisedPct).toFixed(1)}%;"></div>
    </div>
  `;
}

function renderStatusSelector(lectureId, status) {
  const str = s();
  return `
    <div class="status-selector" data-stop-card>
      <button type="button" class="status-btn ${status === 'NOT_STUDIED' ? 'active-not-studied' : ''}"
        data-set-status="${lectureId}" data-val="NOT_STUDIED">${escapeHtml(str.statusNotStudied)}</button>
      <button type="button" class="status-btn ${status === 'STUDIED' ? 'active-studied' : ''}"
        data-set-status="${lectureId}" data-val="STUDIED">${escapeHtml(str.statusStudied)}</button>
      <button type="button" class="status-btn ${status === 'REVISED' ? 'active-revised' : ''}"
        data-set-status="${lectureId}" data-val="REVISED">${escapeHtml(str.statusRevised)}</button>
    </div>
  `;
}

function renderCreatorFooter() {
  return `
    <footer class="creator-footer" aria-hidden="true">
      <span class="creator-footer-line"></span>
      <span>${escapeHtml(s().creatorFooter)}</span>
      <span class="creator-footer-line"></span>
    </footer>
  `;
}

function renderPomodoroCard(boundLectureId = null) {
  const str = s();
  const p = state.pomo;
  const isDetail = boundLectureId != null;
  const isOpen = isDetail || p.expanded || p.running;

  const lecturePickerHtml = !isDetail ? `
    <div>
      <label class="field-label" for="pomo-lec-select">${escapeHtml(str.pomodoroLogToLecture)}</label>
      <select id="pomo-lec-select" class="select" style="padding:9px 12px;font-size:14px;">
        <option value="">${escapeHtml(str.pomodoroNoLecture)}</option>
        ${sortLecturesList(state.lectures).map((l) => {
          const sub = subjectById(l.subjectId);
          return `<option value="${l.id}" ${p.targetLectureId === l.id ? 'selected' : ''}>${escapeHtml(`${sub ? sub.name + ' · ' : ''}${l.name}`)}</option>`;
        }).join('')}
      </select>
    </div>
  ` : '';

  return `
    <section class="card">
      <div class="row-between" data-pomo-toggle style="cursor:${isDetail ? 'default' : 'pointer'};">
        <div class="row">
          <span style="color:var(--primary);display:inline-flex;">${icon('clock', 20)}</span>
          <strong style="font-size:15px;">${escapeHtml(str.pomodoroTitle)}</strong>
        </div>
        <div class="row">
          ${!isOpen ? `<span class="pill" style="background:var(--surface-variant);color:var(--ink-muted);font-variant-numeric:tabular-nums;">${formatClock(p.remainingSec)}</span>` : ''}
          ${!isDetail ? `<span class="muted" style="display:inline-flex;">${icon(isOpen ? 'chevronUp' : 'chevronDown', 18)}</span>` : ''}
        </div>
      </div>

      ${isOpen ? `
        <div class="col" style="gap:10px;margin-top:12px;">
          <div class="phase-tabs">
            <button type="button" class="phase-tab ${p.phase === 'FOCUS' ? 'active' : ''}" data-pomo-phase="FOCUS">${escapeHtml(str.pomodoroFocus)}</button>
            <button type="button" class="phase-tab ${p.phase === 'SHORT_BREAK' ? 'active' : ''}" data-pomo-phase="SHORT_BREAK">${escapeHtml(str.pomodoroShortBreak)}</button>
            <button type="button" class="phase-tab ${p.phase === 'LONG_BREAK' ? 'active' : ''}" data-pomo-phase="LONG_BREAK">${escapeHtml(str.pomodoroLongBreak)}</button>
          </div>

          <div class="pomodoro-time" data-pomo-clock>${formatClock(p.remainingSec)}</div>

          ${p.phase === 'FOCUS' && !p.running ? `
            <div class="row" style="justify-content:center;gap:6px;">
              ${[15, 25, 45, 60].map((mins) => `
                <button type="button" class="chip ${p.focusMinutes === mins ? 'selected' : ''}" data-pomo-mins="${mins}" style="min-height:32px;padding:4px 11px;">${mins}m</button>
              `).join('')}
            </div>
          ` : ''}

          <div class="row-wrap" style="justify-content:center;gap:8px;margin-top:2px;">
            <button type="button" class="btn-primary" id="pomo-start-pause" style="padding-inline:22px;">
              ${icon(p.running ? 'pause' : 'play', 17)} ${escapeHtml(p.running ? str.pomodoroPause : str.pomodoroStart)}
            </button>
            <button type="button" class="btn-outline" id="pomo-reset" style="width:44px;padding:0;" aria-label="${escapeHtml(str.pomodoroReset)}">
              ${icon('reset', 17)}
            </button>
            ${p.phase === 'FOCUS' && (boundLectureId != null || p.targetLectureId != null) ? `
              <button type="button" class="btn-tonal" id="pomo-finish-log" style="min-height:44px;">
                ${icon('check', 16)} ${escapeHtml(str.pomodoroFinishLog)}
              </button>
            ` : ''}
          </div>

          ${lecturePickerHtml}

          ${(boundLectureId != null || p.targetLectureId != null) ? `
            <input id="pomo-tag-input" class="input" type="text" maxlength="100"
              placeholder="${escapeHtml(str.pomodoroNotePlaceholder)}"
              value="${escapeHtml(p.sessionTag)}" style="padding:9px 12px;font-size:14px;" />
          ` : ''}
        </div>
      ` : ''}
    </section>
  `;
}

function renderLectureCard(lec) {
  const str = s();
  const dark = isDarkTheme();
  const matCount = state.materials.filter((m) => m.lectureId === lec.id).length;
  const isSelected = state.selectionMode && state.selectedIds.has(lec.id);
  const sub = subjectById(lec.subjectId);
  const subColor = sub ? getSubjectColor(sub.colorIndex, dark) : 'var(--primary)';

  return `
    <article class="card clickable ${isSelected ? 'selected' : ''} ${lec.isFlagged ? 'flagged-border' : ''}"
      data-lecture-card="${lec.id}">
      <div class="row-between" style="align-items:flex-start;gap:8px;margin-bottom:8px;">
        <div class="col flex-1" style="gap:5px;">
          <div class="row-wrap" style="gap:6px;">
            <span class="pill" style="background:var(--surface-variant);color:var(--ink-muted);">
              ${escapeHtml(str.weekShort(lec.week))}${lec.day ? ` · ${escapeHtml(lec.day)}` : ''}
            </span>
            ${lec.type === 'LAB' ? `
              <span class="pill" style="background:var(--secondary-container);color:var(--on-secondary-container);">
                ${escapeHtml(str.typeLab)}
              </span>
            ` : ''}
            ${lec.isFlagged ? `
              <span class="pill" style="background:color-mix(in srgb,var(--text-accent) 16%,transparent);color:var(--text-accent);">
                ${icon('flagFilled', 12)} ${escapeHtml(str.flaggedBadgeLabel)}
              </span>
            ` : ''}
            ${matCount > 0 ? `
              <span class="pill" style="background:color-mix(in srgb,${subColor} 14%,transparent);color:${subColor};">
                ${icon('material', 12)} ${matCount}
              </span>
            ` : ''}
            ${lec.notes && lec.notes.trim() ? `
              <span class="pill" style="background:var(--surface-variant);color:var(--ink-muted);">
                ${icon('text', 12)}
              </span>
            ` : ''}
          </div>
          <div style="font-size:15.5px;font-weight:700;line-height:1.3;">${escapeHtml(lec.name)}</div>
        </div>
        <button type="button" class="flag-btn ${lec.isFlagged ? 'flagged' : ''}"
          data-toggle-flag="${lec.id}" data-stop-card
          aria-label="${escapeHtml(str.flaggedBadgeLabel)}">
          ${icon(lec.isFlagged ? 'flagFilled' : 'flag', 17)}
        </button>
      </div>
      ${renderStatusSelector(lec.id, lec.status)}
    </article>
  `;
}

// ---- Top Bar Renderer ----

function renderTopBar() {
  const topBar = document.getElementById('top-bar');
  const str = s();
  const themeIcon = state.settings.themeMode === 'DARK' ? 'moon'
    : state.settings.themeMode === 'LIGHT' ? 'sun' : 'themeAuto';

  if (state.selectionMode) {
    topBar.className = 'top-bar selection-bar';
    topBar.innerHTML = `
      <div class="top-bar-left">
        <button type="button" class="icon-btn" id="sel-close-btn" aria-label="${escapeHtml(str.actionClose)}">${icon('close', 21)}</button>
        <strong style="font-size:17px;">${escapeHtml(str.selectedCount(state.selectedIds.size))}</strong>
      </div>
      <div class="top-bar-actions">
        <button type="button" class="btn-text" id="sel-all-btn">${escapeHtml(str.actionAll)}</button>
      </div>
    `;
    return;
  }

  topBar.className = 'top-bar';

  const dark = isDarkTheme();

  if (state.selectedLectureId != null) {
    const lec = lectureById(state.selectedLectureId);
    const sub = lec ? subjectById(lec.subjectId) : null;
    const subColor = sub ? getSubjectColor(sub.colorIndex, dark) : 'var(--ink)';
    topBar.innerHTML = `
      <div class="top-bar-left">
        <button type="button" class="icon-btn" id="nav-back-btn" aria-label="${escapeHtml(str.actionBack)}">${icon('back', 22)}</button>
        <div class="top-bar-title-group">
          <h1 class="top-bar-title" style="font-size:18px;color:${subColor};">${escapeHtml(sub ? sub.name : (lec ? lec.name : ''))}</h1>
        </div>
      </div>
      <div class="top-bar-actions">
        ${lec ? `
          <button type="button" class="icon-btn" id="detail-flag-btn" style="color:${lec.isFlagged ? 'var(--text-accent)' : 'var(--ink)'};" aria-label="${escapeHtml(str.flaggedBadgeLabel)}">
            ${icon(lec.isFlagged ? 'flagFilled' : 'flag', 20)}
          </button>
          <button type="button" class="icon-btn" id="detail-edit-btn" aria-label="${escapeHtml(str.actionEdit)}">${icon('edit', 19)}</button>
          <button type="button" class="icon-btn danger" id="detail-delete-btn" aria-label="${escapeHtml(str.actionDelete)}">${icon('trash', 19)}</button>
          <button type="button" class="icon-btn" id="open-search-btn" aria-label="${escapeHtml(str.actionSearch)}">${icon('search', 19)}</button>
        ` : ''}
      </div>
    `;
    return;
  }

  if (state.selectedSubjectId != null) {
    const sub = subjectById(state.selectedSubjectId);
    const subColor = sub ? getSubjectColor(sub.colorIndex, dark) : 'var(--primary)';
    topBar.innerHTML = `
      <div class="top-bar-left">
        <button type="button" class="icon-btn" id="nav-back-btn" aria-label="${escapeHtml(str.actionBack)}">${icon('back', 22)}</button>
        <div class="row flex-1" style="min-width:0;gap:8px;">
          <span class="dot" style="width:11px;height:11px;background:${subColor};"></span>
          <h1 class="top-bar-title" style="font-size:19px;">${escapeHtml(sub ? sub.name : '')}</h1>
        </div>
      </div>
      <div class="top-bar-actions">
        ${sub ? `<button type="button" class="icon-btn" id="subj-detail-rename-btn" aria-label="${escapeHtml(str.renameSubject)}">${icon('edit', 19)}</button>` : ''}
        <button type="button" class="icon-btn" id="toggle-select-btn" aria-label="Select">${icon('checklist', 20)}</button>
        <button type="button" class="icon-btn" id="open-search-btn" aria-label="${escapeHtml(str.actionSearch)}">${icon('search', 20)}</button>
      </div>
    `;
    return;
  }

  const titleByTab = {
    HOME: str.appTitle,
    SUBJECTS: str.navSubjects,
    PROGRESS: str.navProgress,
    MATERIAL: str.navMaterial
  };

  const showSelectOnTab = state.activeTab === 'SUBJECTS' || state.activeTab === 'MATERIAL';

  topBar.innerHTML = `
    <div class="top-bar-left">
      <div class="top-bar-title-group">
        <h1 class="top-bar-title">${escapeHtml(titleByTab[state.activeTab] || str.appTitle)}</h1>
        ${state.activeTab === 'HOME' ? `<div class="creator-subtitle">${escapeHtml(str.creatorSubtitle)}</div>` : ''}
      </div>
    </div>
    <div class="top-bar-actions">
      ${showSelectOnTab ? `<button type="button" class="icon-btn" id="toggle-select-btn" aria-label="Select">${icon('checklist', 20)}</button>` : ''}
      ${state.activeTab === 'HOME' ? `<button type="button" class="icon-btn" id="home-backup-btn" aria-label="${escapeHtml(str.backupRestoreTitle)}">${icon('backup', 19)}</button>` : ''}
      <button type="button" class="lang-pill-btn" id="lang-toggle-btn" aria-label="Language">${escapeHtml(str.toggleLabel)}</button>
      <button type="button" class="icon-btn" id="theme-toggle-btn" aria-label="Theme">${icon(themeIcon, 20)}</button>
      <button type="button" class="icon-btn" id="open-search-btn" aria-label="${escapeHtml(str.actionSearch)}">${icon('search', 20)}</button>
    </div>
  `;
}

// ---- Screen Renderers ----

function renderHomeView() {
  const str = s();
  const dark = isDarkTheme();
  const total = state.lectures.length;
  const studied = state.lectures.filter((l) => l.status === 'STUDIED').length;
  const revised = state.lectures.filter((l) => l.status === 'REVISED').length;
  const notStudied = total - studied - revised;
  const studiedPct = total > 0 ? ((studied + revised) / total) * 100 : 0;
  const revisedPct = total > 0 ? (revised / total) * 100 : 0;

  // Exam Countdown
  const daysLeft = computeDaysUntilExam(state.settings.examDateIso);
  const examTitle = state.settings.examTitle || str.defaultExamTitle;
  const examHeadline = daysLeft === null ? str.examSetDatePrompt : str.examHeadline(daysLeft);
  const examSub = daysLeft === null ? str.examSetDateSubtitle : formatExamDate(state.settings.examDateIso, str.lang);

  // Today's Focus
  const focusItems = computeTodaysFocus(state.lectures, state.subjects, 3);
  const focusCardHtml = total > 0 ? `
    <section class="card">
      <div class="row-between" style="margin-bottom:8px;">
        <div class="row">
          <span style="color:var(--primary);display:inline-flex;">${icon('sparkle', 19)}</span>
          <strong style="font-size:15.5px;">${escapeHtml(str.todaysFocusTitle)}</strong>
        </div>
        <span class="muted" style="font-size:12px;">${focusItems.length}/3</span>
      </div>
      ${focusItems.length === 0 ? `
        <div class="row" style="padding:8px 0;gap:10px;">
          <span style="color:var(--revised);display:inline-flex;">${icon('checkCircle', 22)}</span>
          <div class="col" style="gap:2px;">
            <strong style="font-size:14.5px;">${escapeHtml(str.todaysFocusAllCaughtUpTitle)}</strong>
            <span class="muted" style="font-size:12.5px;">${escapeHtml(str.todaysFocusAllCaughtUpSubtitle)}</span>
          </div>
        </div>
      ` : `
        <div class="focus-list">
          ${focusItems.map(({ lecture, reason }) => {
            const sub = subjectById(lecture.subjectId);
            const subColor = sub ? getSubjectColor(sub.colorIndex, dark) : 'var(--primary)';
            const pillStyle = reason === 'FLAGGED'
              ? 'background:color-mix(in srgb,var(--text-accent) 16%,transparent);color:var(--text-accent);'
              : reason === 'NEXT_UP'
                ? 'background:var(--primary-container);color:var(--on-primary-container);'
                : 'background:var(--studied-bg);color:var(--studied);';
            const reasonText = reason === 'FLAGGED' ? str.focusReasonFlagged
              : reason === 'NEXT_UP' ? str.focusReasonNextUp : str.focusReasonRevise;
            return `
              <div class="focus-row" data-open-lecture="${lecture.id}">
                <span class="dot" style="background:${subColor};"></span>
                <div class="col flex-1" style="gap:2px;">
                  <div class="focus-title">${escapeHtml(lecture.name)}</div>
                  <div class="focus-meta">${escapeHtml(sub ? sub.name : '')} · ${escapeHtml(str.weekShort(lecture.week))}${lecture.day ? ` · ${escapeHtml(lecture.day)}` : ''}</div>
                </div>
                <span class="pill" style="${pillStyle}">
                  ${reason === 'FLAGGED' ? icon('flagFilled', 11) : ''} ${escapeHtml(reasonText)}
                </span>
              </div>
            `;
          }).join('')}
        </div>
      `}
    </section>
  ` : '';

  // iOS Add-to-Home-Screen tip banner (only shown in iOS Safari browser, dismissible)
  const iosTipHtml = isIosSafariBrowser() && !state.settings.dismissedIosTip ? `
    <div class="ios-install-banner">
      <span style="color:var(--primary);display:inline-flex;flex-shrink:0;">${icon('share', 20)}</span>
      <span class="flex-1">${escapeHtml(str.iosInstallTip)}</span>
      <button type="button" class="icon-btn" id="dismiss-ios-tip" style="width:32px;height:32px;" aria-label="${escapeHtml(str.actionClose)}">${icon('close', 16)}</button>
    </div>
  ` : '';

  // Google Sheets Auto-Sync Card
  const hasDrive = Boolean(state.settings.driveSheetUrl);
  const driveCardHtml = `
    <section class="card">
      <div class="row-between" style="gap:10px;">
        <div class="row flex-1">
          <span style="color:var(--primary);display:inline-flex;flex-shrink:0;">${icon('cloud', 21)}</span>
          <div class="col flex-1" style="gap:2px;">
            <strong class="text-truncate" style="font-size:15px;">${escapeHtml(hasDrive ? (state.settings.driveSheetLabel || str.driveSyncTitle) : str.driveSyncTitle)}</strong>
            <span class="muted text-truncate" style="font-size:12.5px;">
              ${escapeHtml(hasDrive
                ? (state.settings.driveLastSyncError || formatRelativeSync(state.settings.driveLastSyncMillis, str))
                : str.driveLinkPrompt)}
            </span>
          </div>
        </div>
        <div class="row" style="gap:6px;flex-shrink:0;">
          ${hasDrive ? `
            <button type="button" class="btn-tonal" id="home-drive-sync" ${state.isSyncingDrive ? 'disabled' : ''}>
              ${icon('sync', 15)} ${escapeHtml(state.isSyncingDrive ? str.driveSyncing : str.driveSyncNow)}
            </button>
            <button type="button" class="icon-btn" id="home-drive-config" aria-label="${escapeHtml(str.actionEdit)}">${icon('edit', 17)}</button>
          ` : `
            <button type="button" class="btn-tonal" id="home-drive-config">${escapeHtml(str.driveConnect)}</button>
          `}
        </div>
      </div>
    </section>
  `;

  // Empty Onboarding Card if 0 lectures
  const emptyCardHtml = total === 0 ? `
    <section class="card empty-box">
      <div class="empty-icon-circle">${icon('subjects', 28)}</div>
      <strong style="font-size:17px;">${escapeHtml(str.emptyHomeTitle)}</strong>
      <p class="muted" style="font-size:13.5px;margin:0;max-width:340px;line-height:1.45;">${escapeHtml(str.emptyHomeSubtitle)}</p>
      <div class="row-wrap" style="justify-content:center;margin-top:6px;gap:10px;">
        <button type="button" class="btn-primary" id="empty-import-btn">${icon('upload', 17)} ${escapeHtml(str.importFile)}</button>
        <button type="button" class="btn-outline" id="empty-add-btn">${icon('plus', 17)} ${escapeHtml(str.addManually)}</button>
      </div>
    </section>
  ` : '';

  return `
    ${iosTipHtml}

    <section class="hero-card" id="exam-hero-card">
      <div class="flex-1" style="z-index:1;">
        <div class="hero-label">${icon('calendar', 14)} ${escapeHtml(examTitle)}</div>
        <div class="hero-headline">${escapeHtml(examHeadline)}</div>
        <div class="hero-sub">${escapeHtml(examSub)}</div>
      </div>
      <div class="hero-edit-circle">${icon('edit', 19)}</div>
    </section>

    <section class="card clickable" id="overall-progress-card">
      <div class="row-between" style="margin-bottom:10px;">
        <strong style="font-size:15.5px;">${escapeHtml(str.overallProgressTitle)}</strong>
        <span style="font-size:13.5px;font-weight:700;color:var(--primary);">${Math.round(studiedPct)}%</span>
      </div>
      ${renderProgressBar(studiedPct, revisedPct)}
      <div class="row-between" style="margin-top:10px;font-size:12.5px;">
        <span class="row" style="gap:5px;"><span class="dot" style="background:var(--not-studied);"></span><span class="muted">${escapeHtml(str.subjectLeft(notStudied))}</span></span>
        <span class="row" style="gap:5px;"><span class="dot" style="background:var(--studied);"></span><span class="muted">${escapeHtml(str.subjectStudied(studied))}</span></span>
        <span class="row" style="gap:5px;"><span class="dot" style="background:var(--revised);"></span><span class="muted">${escapeHtml(str.subjectRevised(revised))}</span></span>
      </div>
    </section>

    ${focusCardHtml}

    ${renderPomodoroCard(null)}

    <section class="quick-actions">
      <button type="button" class="btn-primary" id="home-import-btn" ${state.isImportingFile ? 'disabled' : ''}>
        ${icon('upload', 17)} ${escapeHtml(str.importExcel)}
      </button>
      <button type="button" class="btn-outline" id="home-add-lec-btn">
        ${icon('plus', 17)} ${escapeHtml(str.addLecture)}
      </button>
      <button type="button" class="square-icon-btn" id="home-import-guide-btn" aria-label="${escapeHtml(str.importGuideTitle)}">
        ${icon('info', 20)}
      </button>
    </section>

    ${driveCardHtml}

    ${emptyCardHtml}

    ${renderCreatorFooter()}
  `;
}

function renderSubjectsView() {
  const str = s();
  const dark = isDarkTheme();
  const sorted = sortSubjectsList(state.subjects);
  const sortMode = state.settings.subjectSort || 'CUSTOM';

  if (sorted.length === 0) {
    return `
      <section class="card empty-box">
        <div class="empty-icon-circle">${icon('subjects', 28)}</div>
        <strong style="font-size:17px;">${escapeHtml(str.emptySubjectsTitle)}</strong>
        <p class="muted" style="font-size:13.5px;margin:0;max-width:340px;line-height:1.45;">${escapeHtml(str.emptySubjectsSubtitle)}</p>
        <button type="button" class="btn-primary" id="empty-add-subj-btn" style="margin-top:6px;">
          ${icon('plus', 17)} ${escapeHtml(str.addSubject)}
        </button>
      </section>
    `;
  }

  return `
    <div class="chip-row">
      ${[
        ['CUSTOM', str.subjectSortCustom],
        ['NAME', str.subjectSortName],
        ['LEAST_DONE', str.subjectSortLeastDone],
        ['MOST_DONE', str.subjectSortMostDone]
      ].map(([key, label]) => `
        <button type="button" class="chip ${sortMode === key ? 'selected' : ''}" data-subj-sort="${key}">${escapeHtml(label)}</button>
      `).join('')}
    </div>

    ${sorted.map((sub, idx) => {
      const stats = computeSubjectStats(sub.id, state.lectures, state.materials);
      const color = getSubjectColor(sub.colorIndex, dark);
      const isSelected = state.selectionMode && state.selectedIds.has(sub.id);

      return `
        <article class="card clickable ${isSelected ? 'selected' : ''}" data-subject-card="${sub.id}">
          <div class="row-between" style="margin-bottom:10px;gap:6px;">
            <div class="row flex-1" style="min-width:0;">
              <span class="dot" style="width:12px;height:12px;background:${color};"></span>
              <strong class="text-truncate" style="font-size:16px;">${escapeHtml(sub.name)}</strong>
            </div>
            ${!state.selectionMode ? `
              <div class="row" style="gap:2px;flex-shrink:0;" data-stop-card>
                ${sortMode === 'CUSTOM' ? `
                  <button type="button" class="icon-btn" style="width:34px;height:34px;${idx === 0 ? 'opacity:0.3;' : ''}" data-subj-up="${sub.id}" ${idx === 0 ? 'disabled' : ''} aria-label="Move up">${icon('arrowUp', 16)}</button>
                  <button type="button" class="icon-btn" style="width:34px;height:34px;${idx === sorted.length - 1 ? 'opacity:0.3;' : ''}" data-subj-down="${sub.id}" ${idx === sorted.length - 1 ? 'disabled' : ''} aria-label="Move down">${icon('arrowDown', 16)}</button>
                ` : ''}
                <button type="button" class="icon-btn" style="width:34px;height:34px;" data-subj-edit="${sub.id}" aria-label="${escapeHtml(str.actionEdit)}">${icon('edit', 16)}</button>
                <button type="button" class="icon-btn danger" style="width:34px;height:34px;" data-subj-del="${sub.id}" aria-label="${escapeHtml(str.actionDelete)}">${icon('trash', 16)}</button>
              </div>
            ` : ''}
          </div>

          ${renderProgressBar(stats.studiedPct, stats.revisedPct, true)}

          <div class="row-wrap" style="margin-top:10px;gap:6px;font-size:12px;">
            <span class="pill" style="background:var(--surface-variant);color:var(--ink-muted);">${escapeHtml(str.subjectLeft(stats.notStudied))}</span>
            <span class="pill" style="background:var(--studied-bg);color:var(--studied);">${escapeHtml(str.subjectStudied(stats.studied))}</span>
            <span class="pill" style="background:var(--revised-bg);color:var(--revised);">${escapeHtml(str.subjectRevised(stats.revised))}</span>
            ${stats.flagged > 0 ? `
              <span class="pill" style="background:color-mix(in srgb,var(--text-accent) 16%,transparent);color:var(--text-accent);">
                ${icon('flagFilled', 11)} ${escapeHtml(str.flaggedSummaryPill(stats.flagged))}
              </span>
            ` : ''}
            ${stats.materialCount > 0 ? `
              <span class="pill" style="background:var(--surface-variant);color:var(--ink-muted);">
                ${icon('material', 11)} ${stats.materialCount}
              </span>
            ` : ''}
          </div>
        </article>
      `;
    }).join('')}
  `;
}

function renderSubjectDetailView() {
  const str = s();
  const dark = isDarkTheme();
  const sub = subjectById(state.selectedSubjectId);
  if (!sub) return '';

  const stats = computeSubjectStats(sub.id, state.lectures, state.materials);
  const color = getSubjectColor(sub.colorIndex, dark);
  const allSubLecs = state.lectures.filter((l) => l.subjectId === sub.id);
  const filtered = state.flaggedOnlyInSubject ? allSubLecs.filter((l) => l.isFlagged) : allSubLecs;
  const sortedLecs = sortLecturesList(filtered);
  const sortMode = state.settings.lectureSort || 'WEEK';

  const completedCount = stats.studied + stats.revised;

  return `
    <section class="card">
      <div class="row-between" style="margin-bottom:8px;">
        <div class="row">
          <span class="dot" style="width:11px;height:11px;background:${color};"></span>
          <strong style="font-size:15px;">${escapeHtml(str.subjectProgressTitle)}</strong>
        </div>
        <span style="font-size:13.5px;font-weight:700;color:${color};">${completedCount}/${stats.total} · ${Math.round(stats.studiedPct)}%</span>
      </div>
      ${renderProgressBar(stats.studiedPct, stats.revisedPct)}
      <div class="row-between" style="margin-top:9px;font-size:12.5px;">
        <span class="muted">${escapeHtml(str.subjectLeft(stats.notStudied))}</span>
        <span style="color:var(--studied);font-weight:600;">${escapeHtml(str.subjectStudied(stats.studied))}</span>
        <span style="color:var(--revised);font-weight:600;">${escapeHtml(str.subjectRevised(stats.revised))}</span>
      </div>
    </section>

    <div class="filter-stack">
      <div class="chip-row">
        <button type="button" class="chip ${state.flaggedOnlyInSubject ? 'amber-selected' : ''}" id="subj-flagged-chip">
          ${icon(state.flaggedOnlyInSubject ? 'flagFilled' : 'flag', 14)}
          ${escapeHtml(stats.flagged > 0 ? str.flaggedChipCount(stats.flagged) : str.flaggedFilterLabel)}
        </button>
        ${[
          ['WEEK', str.sortWeek],
          ['LEAST_DONE', str.sortLeastDone],
          ['NAME', str.sortName]
        ].map(([key, label]) => `
          <button type="button" class="chip ${sortMode === key ? 'selected' : ''}" data-lec-sort="${key}">${escapeHtml(label)}</button>
        `).join('')}
      </div>
      <div class="row-between" style="padding-inline:2px;">
        <span class="muted" style="font-size:12.5px;font-weight:600;">${escapeHtml(str.lecturesCount(sortedLecs.length))}</span>
      </div>
    </div>

    ${sortedLecs.length === 0 ? `
      <section class="card empty-box">
        <strong style="font-size:15.5px;">${escapeHtml(state.flaggedOnlyInSubject ? str.noFlaggedLecturesInSubject : str.emptyHomeTitle)}</strong>
        ${state.flaggedOnlyInSubject ? `
          <button type="button" class="btn-tonal" id="clear-flag-filter-btn">${escapeHtml(str.actionShowAll)}</button>
        ` : ''}
      </section>
    ` : sortedLecs.map((lec) => renderLectureCard(lec)).join('')}
  `;
}

function renderLectureDetailView() {
  const str = s();
  const dark = isDarkTheme();
  const lec = lectureById(state.selectedLectureId);
  if (!lec) return '';

  const sub = subjectById(lec.subjectId);
  const subColor = sub ? getSubjectColor(sub.colorIndex, dark) : 'var(--primary)';
  const attached = state.materials.filter((m) => m.lectureId === lec.id);

  return `
    <section class="card">
      <div class="row-wrap" style="gap:6px;margin-bottom:10px;">
        ${sub ? `
          <span class="pill" style="background:color-mix(in srgb,${subColor} 16%,transparent);color:${subColor};">
            <span class="dot" style="width:7px;height:7px;background:${subColor};"></span>
            ${escapeHtml(sub.name)}
          </span>
        ` : ''}
        <span class="pill" style="background:var(--surface-variant);color:var(--ink-muted);">
          ${escapeHtml(str.weekFull(lec.week))}${lec.day ? ` · ${escapeHtml(lec.day)}` : ''}
        </span>
        ${lec.type === 'LAB' ? `
          <span class="pill" style="background:var(--secondary-container);color:var(--on-secondary-container);">${escapeHtml(str.typeLab)}</span>
        ` : ''}
        ${lec.isFlagged ? `
          <span class="pill" style="background:color-mix(in srgb,var(--text-accent) 16%,transparent);color:var(--text-accent);">
            ${icon('flagFilled', 12)} ${escapeHtml(str.flaggedBadgeLabel)}
          </span>
        ` : ''}
      </div>
      <h2 style="margin:0 0 14px;font-size:20px;line-height:1.3;">${escapeHtml(lec.name)}</h2>
      ${renderStatusSelector(lec.id, lec.status)}
    </section>

    ${renderPomodoroCard(lec.id)}

    <section class="card">
      <div class="row-between" style="margin-bottom:8px;">
        <strong style="font-size:15.5px;">${escapeHtml(str.notesTitle)}</strong>
        <span id="notes-save-status" class="muted" style="font-size:12px;">${escapeHtml(str.savedOffline)}</span>
      </div>
      <textarea id="lecture-notes-input" class="textarea" placeholder="${escapeHtml(str.notesPlaceholder)}">${escapeHtml(lec.notes || '')}</textarea>
    </section>

    <section class="card">
      <div class="row-between" style="margin-bottom:10px;flex-wrap:wrap;gap:8px;">
        <strong style="font-size:15.5px;">${escapeHtml(str.studyMaterialsHeader(attached.length))}</strong>
        <button type="button" class="btn-tonal" id="lec-add-mat-btn">${icon('plus', 15)} ${escapeHtml(str.addMaterial)}</button>
      </div>
      ${attached.length === 0 ? `
        <div class="empty-box" style="padding:14px 8px;">
          <strong style="font-size:14px;">${escapeHtml(str.noMaterialsAttachedTitle)}</strong>
          <span class="muted" style="font-size:12.5px;">${escapeHtml(str.noMaterialsAttachedSubtitle)}</span>
        </div>
      ` : `
        <div class="col" style="gap:8px;">
          ${attached.map((m) => renderMaterialRow(m, false)).join('')}
        </div>
      `}
    </section>
  `;
}

function renderProgressView() {
  const str = s();
  const dark = isDarkTheme();
  const total = state.lectures.length;
  if (total === 0) {
    return `
      <section class="card empty-box">
        <div class="empty-icon-circle">${icon('progress', 28)}</div>
        <strong style="font-size:17px;">${escapeHtml(str.noProgressTitle)}</strong>
        <p class="muted" style="font-size:13.5px;margin:0;max-width:340px;line-height:1.45;">${escapeHtml(str.noProgressSubtitle)}</p>
      </section>
      ${renderCreatorFooter()}
    `;
  }

  const studied = state.lectures.filter((l) => l.status === 'STUDIED').length;
  const revised = state.lectures.filter((l) => l.status === 'REVISED').length;
  const notStudied = total - studied - revised;
  const mastery = Math.round(((studied * 0.5 + revised) / total) * 100);

  // SVG Donut math
  const r = 48;
  const circ = 2 * Math.PI * r;
  const revLen = (revised / total) * circ;
  const stuLen = (studied / total) * circ;

  // Pace calculations
  const daysLeft = computeDaysUntilExam(state.settings.examDateIso);
  let paceHtml = '';
  if (daysLeft != null && daysLeft > 0) {
    const firstPassText = notStudied === 0
      ? str.paceDone
      : (notStudied / daysLeft >= 1 ? str.perDayRate(notStudied / daysLeft) : str.onePerDays(Math.max(1, Math.round(daysLeft / notStudied))));
    const unrevised = total - revised;
    const revText = unrevised === 0
      ? str.paceAllRevised
      : (unrevised / daysLeft >= 1 ? str.perDayRate(unrevised / daysLeft) : str.onePerDays(Math.max(1, Math.round(daysLeft / unrevised))));
    paceHtml = `
      <section class="card">
        <strong style="font-size:15.5px;display:block;margin-bottom:10px;">${escapeHtml(str.studyPaceTargetTitle)}</strong>
        <div class="stats-grid">
          <div style="background:var(--surface-variant);border-radius:14px;padding:12px;">
            <div class="muted" style="font-size:12px;">${escapeHtml(str.firstPassLeft(notStudied))}</div>
            <div style="font-size:19px;font-weight:800;color:var(--studied);margin-top:4px;">${escapeHtml(firstPassText)}</div>
          </div>
          <div style="background:var(--surface-variant);border-radius:14px;padding:12px;">
            <div class="muted" style="font-size:12px;">${escapeHtml(str.fullRevisionLeft(daysLeft))}</div>
            <div style="font-size:19px;font-weight:800;color:var(--revised);margin-top:4px;">${escapeHtml(revText)}</div>
          </div>
        </div>
      </section>
    `;
  }

  // Weekly breakdown
  const weeksMap = new Map();
  for (const l of state.lectures) {
    if (!weeksMap.has(l.week)) weeksMap.set(l.week, { total: 0, studied: 0, revised: 0 });
    const bucket = weeksMap.get(l.week);
    bucket.total++;
    if (l.status === 'STUDIED') bucket.studied++;
    if (l.status === 'REVISED') bucket.revised++;
  }
  const weeks = [...weeksMap.entries()].sort((a, b) => a[0] - b[0]);
  const maxWeekTotal = Math.max(1, ...weeks.map(([, b]) => b.total));

  // Activity breakdown
  const lectureItems = state.lectures.filter((l) => l.type !== 'LAB');
  const labItems = state.lectures.filter((l) => l.type === 'LAB');
  const lectureDone = lectureItems.filter((l) => l.status !== 'NOT_STUDIED').length;
  const labDone = labItems.filter((l) => l.status !== 'NOT_STUDIED').length;
  const notesWritten = state.lectures.filter((l) => l.notes && l.notes.trim().length > 0).length;
  const totalFocusLogs = state.lectures.reduce((sum, l) => sum + countFocusLogs(l.notes), 0);

  // Subject readiness (lowest readiness first)
  const readinessList = state.subjects
    .map((sub) => ({ sub, stats: computeSubjectStats(sub.id, state.lectures, state.materials) }))
    .filter((x) => x.stats.total > 0)
    .sort((a, b) => a.stats.readiness - b.stats.readiness);

  return `
    <section class="card row" style="gap:18px;">
      <svg width="118" height="118" viewBox="0 0 120 120" style="flex-shrink:0;">
        <circle cx="60" cy="60" r="${r}" fill="none" stroke="var(--surface-variant)" stroke-width="13"/>
        <circle cx="60" cy="60" r="${r}" fill="none" stroke="var(--studied)" stroke-width="13"
          stroke-dasharray="${(revLen + stuLen).toFixed(2)} ${circ.toFixed(2)}"
          transform="rotate(-90 60 60)" stroke-linecap="round"/>
        <circle cx="60" cy="60" r="${r}" fill="none" stroke="var(--revised)" stroke-width="13"
          stroke-dasharray="${revLen.toFixed(2)} ${circ.toFixed(2)}"
          transform="rotate(-90 60 60)" stroke-linecap="round"/>
        <text x="60" y="57" text-anchor="middle" fill="var(--ink)" font-size="21" font-weight="800">${mastery}%</text>
        <text x="60" y="74" text-anchor="middle" fill="var(--ink-muted)" font-size="10.5" font-weight="600">${escapeHtml(str.navProgress)}</text>
      </svg>
      <div class="col flex-1" style="gap:8px;">
        <strong style="font-size:16px;">${escapeHtml(str.masteryScore(mastery))}</strong>
        <div class="row-between" style="font-size:13px;"><span class="row"><span class="dot" style="background:var(--revised);"></span>${escapeHtml(str.statusRevised)}</span><strong>${revised}</strong></div>
        <div class="row-between" style="font-size:13px;"><span class="row"><span class="dot" style="background:var(--studied);"></span>${escapeHtml(str.statusStudied)}</span><strong>${studied}</strong></div>
        <div class="row-between" style="font-size:13px;"><span class="row"><span class="dot" style="background:var(--not-studied);"></span>${escapeHtml(str.statusNotStudied)}</span><strong>${notStudied}</strong></div>
      </div>
    </section>

    ${paceHtml}

    <section class="card">
      <strong style="font-size:15.5px;display:block;margin-bottom:10px;">${escapeHtml(str.progressByWeekTitle)}</strong>
      <div class="weekly-bars">
        ${weeks.map(([wk, b]) => {
          const trackH = Math.max(24, Math.round((b.total / maxWeekTotal) * 96));
          const stuH = Math.round(((b.studied + b.revised) / b.total) * trackH);
          const revH = Math.round((b.revised / b.total) * trackH);
          return `
            <div class="week-col">
              <span class="muted" style="font-size:11px;">${b.studied + b.revised}/${b.total}</span>
              <div class="week-bar-outer">
                <div class="week-bar-track" style="height:${trackH}px;">
                  <div class="week-bar-studied" style="height:${stuH}px;"></div>
                  <div class="week-bar-revised" style="height:${revH}px;"></div>
                </div>
              </div>
              <strong style="font-size:12px;">${escapeHtml(str.weekShort(wk))}</strong>
            </div>
          `;
        }).join('')}
      </div>
    </section>

    <section class="stats-grid">
      <div class="stat-tile">
        <span class="muted" style="font-size:12px;">${escapeHtml(str.lecturesLabel)}</span>
        <div class="stat-tile-value">${lectureDone}/${lectureItems.length}</div>
        <span class="muted" style="font-size:11.5px;">${escapeHtml(str.completedLower)}</span>
      </div>
      <div class="stat-tile">
        <span class="muted" style="font-size:12px;">${escapeHtml(str.labsLabel)}</span>
        <div class="stat-tile-value">${labDone}/${labItems.length}</div>
        <span class="muted" style="font-size:11.5px;">${escapeHtml(str.completedLower)}</span>
      </div>
      <div class="stat-tile">
        <span class="muted" style="font-size:12px;">${escapeHtml(str.notesWrittenLabel)}</span>
        <div class="stat-tile-value">${notesWritten}</div>
        <span class="muted" style="font-size:11.5px;">${escapeHtml(str.lecturesNotedSubtitle)}</span>
      </div>
      <div class="stat-tile">
        <span class="muted" style="font-size:12px;">${escapeHtml(str.focusLogsLabel)}</span>
        <div class="stat-tile-value">${totalFocusLogs}</div>
        <span class="muted" style="font-size:11.5px;">${escapeHtml(str.materialsSavedSub(state.materials.length))}</span>
      </div>
    </section>

    <section class="card">
      <div class="row-between" style="margin-bottom:10px;">
        <strong style="font-size:15.5px;">${escapeHtml(str.subjectReadinessTitle)}</strong>
        <span class="muted" style="font-size:12px;">${escapeHtml(str.needsFocusFirst)}</span>
      </div>
      <div class="col" style="gap:12px;">
        ${readinessList.map(({ sub, stats }) => {
          const color = getSubjectColor(sub.colorIndex, dark);
          return `
            <div class="col" style="gap:5px;cursor:pointer;" data-open-subject="${sub.id}">
              <div class="row-between">
                <span class="row text-truncate"><span class="dot" style="background:${color};"></span><strong style="font-size:14px;">${escapeHtml(sub.name)}</strong></span>
                <span style="font-size:13px;font-weight:700;color:${color};">${stats.readiness}%</span>
              </div>
              ${renderProgressBar(stats.studiedPct, stats.revisedPct, true)}
            </div>
          `;
        }).join('')}
      </div>
    </section>

    ${renderCreatorFooter()}
  `;
}

function renderMaterialRow(mat, showContextBadges = true) {
  const str = s();
  const dark = isDarkTheme();
  const accentMap = {
    PDF: ['var(--pdf-accent)', 'filePdf', str.materialPdf],
    IMAGE: ['var(--image-accent)', 'image', str.materialImage],
    LINK: ['var(--link-accent)', 'link', str.materialLink],
    TEXT: ['var(--text-accent)', 'text', str.materialText]
  };
  const [accent, ic, typeLabel] = accentMap[mat.type] || accentMap.LINK;
  const sub = subjectById(mat.subjectId);
  const subColor = sub ? getSubjectColor(sub.colorIndex, dark) : 'var(--primary)';
  const lec = mat.lectureId != null ? lectureById(mat.lectureId) : null;
  const isSelected = state.selectionMode && state.selectedIds.has(mat.id);

  // Leading visual: live image thumbnail for stored IMAGE Blobs, or 48px colored rounded-square badge (matches Android MaterialCard.kt)
  let leadingHtml;
  if (mat.type === 'IMAGE' && mat.blob instanceof Blob) {
    const thumbUrl = registerThumbUrl(mat.blob);
    leadingHtml = `<img class="mat-thumb" src="${thumbUrl}" alt="${escapeHtml(mat.title)}" loading="lazy" />`;
  } else {
    leadingHtml = `
      <div class="mat-icon-badge" style="background:color-mix(in srgb,${accent} 15%,transparent);color:${accent};">
        ${icon(ic, 22)}
      </div>
    `;
  }

  // Contextual subtitle (matches Android MaterialCard.kt)
  let subtitle = '';
  if (showContextBadges && lec) {
    subtitle = lec.name;
  } else if (mat.type === 'LINK') {
    subtitle = mat.content || '';
  } else if (mat.type === 'TEXT') {
    const clean = String(mat.content || '').replace(/\s+/g, ' ').trim();
    subtitle = clean !== mat.title ? clean : '';
  } else if (mat.type === 'PDF') {
    subtitle = mat.fileName || str.savedOfflinePdf;
  } else if (mat.type === 'IMAGE') {
    subtitle = mat.fileName || str.savedOfflineImage;
  }

  return `
    <article class="card clickable row ${isSelected ? 'selected' : ''}" data-material-card="${mat.id}" style="padding:12px 14px;gap:12px;align-items:center;">
      ${leadingHtml}
      <div class="col flex-1" style="gap:3px;min-width:0;">
        <div class="row" style="gap:6px;min-width:0;">
          <span class="pill" style="padding:2px 8px;font-size:10.5px;background:color-mix(in srgb,${accent} 14%,transparent);color:${accent};">
            ${escapeHtml(typeLabel)}
          </span>
          ${showContextBadges && sub ? `
            <span class="text-truncate" style="font-size:11.5px;font-weight:700;color:${subColor};">
              ${escapeHtml(sub.name)}
            </span>
          ` : ''}
        </div>
        <div class="line-clamp-2" style="font-size:14.5px;font-weight:700;line-height:1.3;">${escapeHtml(mat.title)}</div>
        ${subtitle ? `<div class="muted text-truncate" style="font-size:12px;">${escapeHtml(subtitle)}</div>` : ''}
      </div>
      ${!state.selectionMode ? `
        <button type="button" class="icon-btn danger" style="width:36px;height:36px;" data-mat-del="${mat.id}" data-stop-card aria-label="${escapeHtml(str.actionDelete)}">
          ${icon('trash', 17)}
        </button>
      ` : ''}
    </article>
  `;
}

function renderMaterialView() {
  const str = s();
  const dark = isDarkTheme();
  const filtered = state.materials
    .filter((m) => state.materialFilterSubjectId == null || m.subjectId === state.materialFilterSubjectId)
    .filter((m) => state.materialFilterType === 'ALL' || m.type === state.materialFilterType)
    .sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0));

  const hasFilters = state.materialFilterSubjectId != null || state.materialFilterType !== 'ALL';
  const sortedSubjects = sortSubjectsList(state.subjects);

  // Matches Android MaterialLibraryScreen.kt: Type filter row FIRST (with icons), Subject filter row SECOND (with color dots + counts), then X items label
  return `
    <div class="filter-stack">
      <div class="chip-row">
        ${[
          ['ALL', null, str.allTypes],
          ['PDF', 'filePdf', str.materialPdf],
          ['IMAGE', 'image', str.materialImage],
          ['LINK', 'link', str.materialLink],
          ['TEXT', 'text', str.materialText]
        ].map(([key, ic, label]) => `
          <button type="button" class="chip ${state.materialFilterType === key ? 'selected' : ''}" data-mat-type-filter="${key}">
            ${ic ? icon(ic, 14) : ''}<span>${escapeHtml(label)}</span>
          </button>
        `).join('')}
      </div>

      ${sortedSubjects.length > 0 ? `
        <div class="chip-row">
          <button type="button" class="chip ${state.materialFilterSubjectId == null ? 'selected' : ''}" data-mat-subj-filter="">
            <span>${escapeHtml(str.allSubjects)}</span>
          </button>
          ${sortedSubjects.map((sub) => {
            const matCount = state.materials.filter((m) => m.subjectId === sub.id).length;
            const color = getSubjectColor(sub.colorIndex, dark);
            return `
              <button type="button" class="chip ${state.materialFilterSubjectId === sub.id ? 'selected' : ''}" data-mat-subj-filter="${sub.id}">
                <span class="dot" style="width:7px;height:7px;background:${color};"></span>
                <span>${escapeHtml(sub.name)}${matCount > 0 ? ` (${matCount})` : ''}</span>
              </button>
            `;
          }).join('')}
        </div>
      ` : ''}

      <div class="row-between" style="padding-inline:2px;">
        <span class="muted" style="font-size:12.5px;font-weight:600;">${escapeHtml(str.itemsCount(filtered.length))}</span>
        ${hasFilters ? `<button type="button" class="btn-text" id="mat-reset-inline" style="min-height:28px;padding:2px 6px;font-size:12.5px;">${escapeHtml(str.actionResetFilters)}</button>` : ''}
      </div>
    </div>

    ${filtered.length === 0 ? `
      <section class="card empty-box">
        <div class="empty-icon-circle">${icon('material', 28)}</div>
        <strong style="font-size:16.5px;">${escapeHtml(state.materials.length > 0 && hasFilters ? str.noMaterialsMatchFilters : str.emptyMaterialsTitle)}</strong>
        <p class="muted" style="font-size:13.5px;margin:0;max-width:340px;line-height:1.45;">${escapeHtml(str.emptyMaterialsSubtitle)}</p>
        <div class="row-wrap" style="justify-content:center;margin-top:6px;gap:10px;">
          ${hasFilters ? `<button type="button" class="btn-tonal" id="mat-reset-filters">${escapeHtml(str.actionResetFilters)}</button>` : ''}
          <button type="button" class="btn-primary" id="mat-empty-add-btn">${icon('plus', 16)} ${escapeHtml(str.addMaterial)}</button>
        </div>
      </section>
    ` : filtered.map((m) => renderMaterialRow(m, true)).join('')}
  `;
}

// ---- Bottom Nav, FAB & Mass Action Bar ----

function renderChrome() {
  const str = s();
  const isDetail = state.selectedSubjectId != null || state.selectedLectureId != null;

  // Main content padding mode
  document.getElementById('main-content').classList.toggle('detail-mode', isDetail);

  // Bottom Navigation
  const bottomNav = document.getElementById('bottom-nav');
  bottomNav.classList.toggle('hidden', isDetail);
  if (!isDetail) {
    const tabs = [
      ['HOME', 'home', str.navHome],
      ['SUBJECTS', 'subjects', str.navSubjects],
      ['PROGRESS', 'progress', str.navProgress],
      ['MATERIAL', 'material', str.navMaterial]
    ];
    bottomNav.innerHTML = tabs.map(([key, ic, label]) => `
      <button type="button" class="nav-item ${state.activeTab === key ? 'active' : ''}" data-nav-tab="${key}">
        <span class="nav-item-pill">${icon(ic, 20)}</span>
        <span>${escapeHtml(label)}</span>
      </button>
    `).join('');
  }

  // FAB (shown on Home, Subjects, Material, and Subject Detail — matches Android BlockTrackerApp.kt)
  const fab = document.getElementById('fab-btn');
  const showFab = !state.selectionMode && (
    (state.selectedLectureId == null && state.selectedSubjectId != null) ||
    (!isDetail && (state.activeTab === 'HOME' || state.activeTab === 'SUBJECTS' || state.activeTab === 'MATERIAL'))
  );
  fab.classList.toggle('hidden', !showFab);
  fab.classList.toggle('detail-fab', isDetail);
  if (showFab) fab.innerHTML = icon('plus', 24);

  // Mass Action Bar
  const massHost = document.getElementById('mass-action-host');
  const showMass = state.selectionMode && state.selectedIds.size > 0;
  massHost.classList.toggle('hidden', !showMass);
  massHost.classList.toggle('detail-mass', isDetail);

  if (showMass) {
    if (state.selectedSubjectId != null) {
      massHost.innerHTML = `
        <div class="mass-action-bar">
          <div class="row-wrap" style="gap:6px;">
            <button type="button" class="btn-tonal" data-mass-status="NOT_STUDIED">${escapeHtml(str.statusNotStudied)}</button>
            <button type="button" class="btn-tonal" data-mass-status="STUDIED">${escapeHtml(str.statusStudied)}</button>
            <button type="button" class="btn-tonal" data-mass-status="REVISED">${escapeHtml(str.statusRevised)}</button>
            <button type="button" class="btn-outline" style="min-height:40px;padding:6px 12px;" id="mass-move-btn">${icon('move', 15)} ${escapeHtml(str.actionMove)}</button>
          </div>
          <button type="button" class="btn-danger" style="min-height:40px;padding:6px 12px;" id="mass-delete-btn">${icon('trash', 15)} ${escapeHtml(str.actionDelete)}</button>
        </div>
      `;
    } else {
      massHost.innerHTML = `
        <div class="mass-action-bar">
          <strong style="font-size:14px;">${escapeHtml(str.selectedCount(state.selectedIds.size))}</strong>
          <button type="button" class="btn-danger" style="min-height:40px;padding:6px 14px;" id="mass-delete-btn">
            ${icon('trash', 15)} ${escapeHtml(str.actionDelete)}
          </button>
        </div>
      `;
    }
  }
}

// ---- Global Search Overlay ----

function renderSearchOverlay() {
  const overlay = document.getElementById('search-overlay');
  overlay.classList.toggle('hidden', !state.searchOpen);
  if (!state.searchOpen) return;

  const str = s();
  const dark = isDarkTheme();
  const q = state.searchQuery.trim().toLowerCase();

  let resultsHtml = '';
  if (!q) {
    resultsHtml = `
      <div class="empty-box" style="padding-top:44px;">
        <div class="empty-icon-circle">${icon('search', 26)}</div>
        <strong style="font-size:16px;">${escapeHtml(str.searchEmptyPrompt)}</strong>
        <p class="muted" style="font-size:13.5px;margin:0;max-width:320px;line-height:1.45;">${escapeHtml(str.searchEmptySubtitle)}</p>
      </div>
    `;
  } else {
    const isFlagQuery = q.includes('flag') || q.includes('high') || q.includes('مهم') || q.includes('مميز');
    const matchedSubjs = state.subjects.filter((sub) => sub.name.toLowerCase().includes(q));
    const matchedLecs = state.lectures.filter((lec) => {
      const sub = subjectById(lec.subjectId);
      return lec.name.toLowerCase().includes(q) ||
        (lec.notes || '').toLowerCase().includes(q) ||
        (sub && sub.name.toLowerCase().includes(q)) ||
        (isFlagQuery && lec.isFlagged);
    });
    const matchedMats = state.materials.filter((m) =>
      m.title.toLowerCase().includes(q) || (m.content || '').toLowerCase().includes(q)
    );

    if (!matchedSubjs.length && !matchedLecs.length && !matchedMats.length) {
      resultsHtml = `<div class="empty-box" style="padding-top:48px;"><strong>${escapeHtml(str.searchNoResults)}</strong></div>`;
    } else {
      if (matchedSubjs.length) {
        resultsHtml += `<span class="field-label">${escapeHtml(str.navSubjects)}</span>`;
        resultsHtml += matchedSubjs.map((sub) => `
          <div class="card clickable row" data-search-subj="${sub.id}" style="padding:12px 14px;">
            <span class="dot" style="background:${getSubjectColor(sub.colorIndex, dark)};"></span>
            <strong class="flex-1">${escapeHtml(sub.name)}</strong>
            ${icon('chevronRight', 18)}
          </div>
        `).join('');
      }
      if (matchedLecs.length) {
        resultsHtml += `<span class="field-label" style="margin-top:6px;">${escapeHtml(str.lecturesLabel)}</span>`;
        resultsHtml += matchedLecs.map((lec) => {
          const sub = subjectById(lec.subjectId);
          return `
            <div class="card clickable row-between" data-search-lec="${lec.id}" style="padding:12px 14px;">
              <div class="col flex-1" style="gap:2px;">
                <strong class="text-truncate" style="font-size:14.5px;">${escapeHtml(lec.name)}</strong>
                <span class="muted text-truncate" style="font-size:12px;">${escapeHtml(sub ? sub.name : '')} · ${escapeHtml(str.weekShort(lec.week))}</span>
              </div>
              ${lec.isFlagged ? `<span style="color:var(--text-accent);">${icon('flagFilled', 16)}</span>` : icon('chevronRight', 17)}
            </div>
          `;
        }).join('');
      }
      if (matchedMats.length) {
        resultsHtml += `<span class="field-label" style="margin-top:6px;">${escapeHtml(str.navMaterial)}</span>`;
        resultsHtml += matchedMats.map((m) => `
          <div class="card clickable row" data-search-mat="${m.id}" style="padding:12px 14px;">
            <strong class="flex-1 text-truncate" style="font-size:14px;">${escapeHtml(m.title)}</strong>
            <span class="pill" style="background:var(--surface-variant);color:var(--ink-muted);">${escapeHtml(m.type)}</span>
          </div>
        `).join('');
      }
    }
  }

  // Keep search input focus intact if already mounted
  const existingInput = document.getElementById('global-search-input');
  if (!existingInput) {
    overlay.innerHTML = `
      <div class="search-header">
        <button type="button" class="icon-btn" id="close-search-btn" aria-label="${escapeHtml(str.actionBack)}">${icon('back', 22)}</button>
        <input id="global-search-input" class="input flex-1" type="search"
          placeholder="${escapeHtml(str.searchPlaceholder)}"
          value="${escapeHtml(state.searchQuery)}" style="border:none;background:transparent;padding:8px 4px;" />
        <button type="button" class="icon-btn" id="clear-search-btn" aria-label="${escapeHtml(str.actionClose)}">${icon('close', 19)}</button>
      </div>
      <div id="search-results-body" class="search-body">${resultsHtml}</div>
    `;
    const input = document.getElementById('global-search-input');
    input.focus();
    input.addEventListener('input', () => {
      state.searchQuery = input.value;
      renderSearchOverlay();
    });
    document.getElementById('close-search-btn').addEventListener('click', () => {
      state.searchOpen = false;
      state.searchQuery = '';
      overlay.innerHTML = '';
      overlay.classList.add('hidden');
    });
    document.getElementById('clear-search-btn').addEventListener('click', () => {
      state.searchQuery = '';
      input.value = '';
      input.focus();
      renderSearchOverlay();
    });
  } else {
    document.getElementById('search-results-body').innerHTML = resultsHtml;
  }

  // Wire search result taps
  const body = document.getElementById('search-results-body');
  if (!body) return;
  body.querySelectorAll('[data-search-subj]').forEach((el) => {
    el.addEventListener('click', () => {
      const id = Number(el.dataset.searchSubj);
      state.searchOpen = false;
      overlay.innerHTML = '';
      overlay.classList.add('hidden');
      openSubjectDetail(id);
    });
  });
  body.querySelectorAll('[data-search-lec]').forEach((el) => {
    el.addEventListener('click', () => {
      const id = Number(el.dataset.searchLec);
      state.searchOpen = false;
      overlay.innerHTML = '';
      overlay.classList.add('hidden');
      openLectureDetail(id);
    });
  });
  body.querySelectorAll('[data-search-mat]').forEach((el) => {
    el.addEventListener('click', () => {
      const mat = state.materials.find((m) => m.id === Number(el.dataset.searchMat));
      if (mat) showMaterialViewerModal(makeCtx(), mat);
    });
  });
}

// ---- Master Render & Event Binding ----

function render() {
  revokeThumbUrls();
  renderTopBar();

  const main = document.getElementById('main-content');
  if (state.selectedLectureId != null) {
    main.innerHTML = renderLectureDetailView();
  } else if (state.selectedSubjectId != null) {
    main.innerHTML = renderSubjectDetailView();
  } else if (state.activeTab === 'HOME') {
    main.innerHTML = renderHomeView();
  } else if (state.activeTab === 'SUBJECTS') {
    main.innerHTML = renderSubjectsView();
  } else if (state.activeTab === 'PROGRESS') {
    main.innerHTML = renderProgressView();
  } else {
    main.innerHTML = renderMaterialView();
  }

  renderChrome();
  bindScreenEvents();
}

function bindScreenEvents() {
  const ctx = makeCtx();
  const str = s();

  // Top bar actions
  const backBtn = document.getElementById('nav-back-btn');
  if (backBtn) backBtn.addEventListener('click', navigateBack);

  const searchBtn = document.getElementById('open-search-btn');
  if (searchBtn) {
    searchBtn.addEventListener('click', () => {
      state.searchOpen = true;
      renderSearchOverlay();
    });
  }

  const langBtn = document.getElementById('lang-toggle-btn');
  if (langBtn) {
    langBtn.addEventListener('click', async () => {
      const next = state.settings.appLanguage === 'ar' ? 'en' : 'ar';
      await saveSettings({ appLanguage: next });
      await reload();
      toast(s().msgLanguageSwitched);
    });
  }

  const themeBtn = document.getElementById('theme-toggle-btn');
  if (themeBtn) {
    themeBtn.addEventListener('click', async () => {
      const order = ['SYSTEM', 'LIGHT', 'DARK'];
      const next = order[(order.indexOf(state.settings.themeMode) + 1) % order.length];
      await saveSettings({ themeMode: next });
      await reload();
      const label = next === 'DARK' ? str.themeDark : next === 'LIGHT' ? str.themeLight : str.themeSystem;
      toast(label);
    });
  }

  const toggleSelectBtn = document.getElementById('toggle-select-btn');
  if (toggleSelectBtn) {
    toggleSelectBtn.addEventListener('click', () => {
      state.selectionMode = true;
      state.selectedIds.clear();
      render();
    });
  }

  const selCloseBtn = document.getElementById('sel-close-btn');
  if (selCloseBtn) {
    selCloseBtn.addEventListener('click', () => {
      clearSelection();
      render();
    });
  }

  const selAllBtn = document.getElementById('sel-all-btn');
  if (selAllBtn) {
    selAllBtn.addEventListener('click', () => {
      let ids = [];
      if (state.selectedSubjectId != null) {
        ids = state.lectures
          .filter((l) => l.subjectId === state.selectedSubjectId && (!state.flaggedOnlyInSubject || l.isFlagged))
          .map((l) => l.id);
      } else if (state.activeTab === 'SUBJECTS') {
        ids = state.subjects.map((x) => x.id);
      } else if (state.activeTab === 'MATERIAL') {
        ids = state.materials
          .filter((m) => state.materialFilterSubjectId == null || m.subjectId === state.materialFilterSubjectId)
          .filter((m) => state.materialFilterType === 'ALL' || m.type === state.materialFilterType)
          .map((m) => m.id);
      }
      if (state.selectedIds.size === ids.length) state.selectedIds.clear();
      else state.selectedIds = new Set(ids);
      render();
    });
  }

  // Bottom navigation tabs
  document.querySelectorAll('[data-nav-tab]').forEach((btn) => {
    btn.addEventListener('click', () => navigateToTab(btn.dataset.navTab));
  });

  // FAB action
  const fab = document.getElementById('fab-btn');
  fab.onclick = () => {
    if (state.selectedSubjectId != null) {
      showAddEditLectureModal(ctx, null, state.selectedSubjectId);
    } else if (state.activeTab === 'HOME') {
      showAddEditLectureModal(ctx, null, null);
    } else if (state.activeTab === 'SUBJECTS') {
      showSubjectModal(ctx, null);
    } else if (state.activeTab === 'MATERIAL') {
      showAddMaterialModal(ctx, state.materialFilterSubjectId, null);
    }
  };

  // Mass actions
  document.querySelectorAll('[data-mass-status]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const targetStatus = btn.dataset.massStatus;
      const now = Date.now();
      const updated = state.lectures
        .filter((l) => state.selectedIds.has(l.id))
        .map((l) => ({ ...l, status: targetStatus, updatedAt: now }));
      await updateLecturesBatch(updated);
      clearSelection();
      await reload();
    });
  });

  const massMoveBtn = document.getElementById('mass-move-btn');
  if (massMoveBtn) {
    massMoveBtn.addEventListener('click', () => {
      showBulkMoveModal(ctx, async (targetSubjId) => {
        const now = Date.now();
        const updated = state.lectures
          .filter((l) => state.selectedIds.has(l.id))
          .map((l) => ({ ...l, subjectId: targetSubjId, updatedAt: now }));
        await updateLecturesBatch(updated);
        clearSelection();
        await reload();
      });
    });
  }

  const massDeleteBtn = document.getElementById('mass-delete-btn');
  if (massDeleteBtn) {
    massDeleteBtn.addEventListener('click', () => {
      const ids = [...state.selectedIds];
      showConfirmModal(ctx, str.actionDelete, `${str.selectedCount(ids.length)}?`, str.actionDelete, async () => {
        if (state.selectedSubjectId != null) {
          await deleteLecturesCascade(ids);
        } else if (state.activeTab === 'SUBJECTS') {
          await deleteSubjectsCascade(ids);
        } else if (state.activeTab === 'MATERIAL') {
          await deleteMaterialsByIds(ids);
        }
        clearSelection();
        await reload();
      });
    });
  }

  // ---- Home bindings ----
  const dismissIosTip = document.getElementById('dismiss-ios-tip');
  if (dismissIosTip) {
    dismissIosTip.addEventListener('click', async () => {
      await saveSettings({ dismissedIosTip: true });
      await reload();
    });
  }

  const examHero = document.getElementById('exam-hero-card');
  if (examHero) examHero.addEventListener('click', () => showExamCountdownModal(ctx));

  const overallProg = document.getElementById('overall-progress-card');
  if (overallProg) overallProg.addEventListener('click', () => navigateToTab('PROGRESS'));

  document.querySelectorAll('[data-open-lecture]').forEach((el) => {
    el.addEventListener('click', () => openLectureDetail(Number(el.dataset.openLecture)));
  });

  document.querySelectorAll('[data-open-subject]').forEach((el) => {
    el.addEventListener('click', () => openSubjectDetail(Number(el.dataset.openSubject)));
  });

  const triggerImport = () => {
    const inp = document.getElementById('spreadsheet-file-input');
    inp.value = '';
    inp.click();
  };

  const homeImport = document.getElementById('home-import-btn');
  if (homeImport) homeImport.addEventListener('click', triggerImport);
  const emptyImport = document.getElementById('empty-import-btn');
  if (emptyImport) emptyImport.addEventListener('click', triggerImport);

  const homeAddLec = document.getElementById('home-add-lec-btn');
  if (homeAddLec) homeAddLec.addEventListener('click', () => showAddEditLectureModal(ctx, null, null));
  const emptyAdd = document.getElementById('empty-add-btn');
  if (emptyAdd) emptyAdd.addEventListener('click', () => showAddEditLectureModal(ctx, null, null));

  const homeBackup = document.getElementById('home-backup-btn');
  if (homeBackup) homeBackup.addEventListener('click', () => showBackupModal(ctx));

  const homeImportGuide = document.getElementById('home-import-guide-btn');
  if (homeImportGuide) homeImportGuide.addEventListener('click', () => showImportGuideModal(ctx, triggerImport));

  const subjDetailRenameBtn = document.getElementById('subj-detail-rename-btn');
  if (subjDetailRenameBtn && state.selectedSubjectId != null) {
    subjDetailRenameBtn.addEventListener('click', () => {
      const sub = subjectById(state.selectedSubjectId);
      if (sub) showSubjectModal(ctx, sub);
    });
  }

  const driveCfg = document.getElementById('home-drive-config');
  if (driveCfg) driveCfg.addEventListener('click', () => showDriveSyncModal(ctx));

  const driveSyncBtn = document.getElementById('home-drive-sync');
  if (driveSyncBtn) driveSyncBtn.addEventListener('click', () => syncDriveNow(true));

  // ---- Pomodoro bindings ----
  const pomoToggle = document.querySelector('[data-pomo-toggle]');
  if (pomoToggle && state.selectedLectureId == null) {
    pomoToggle.addEventListener('click', () => {
      state.pomo.expanded = !state.pomo.expanded;
      render();
    });
  }

  document.querySelectorAll('[data-pomo-phase]').forEach((btn) => {
    btn.addEventListener('click', () => {
      pausePomo();
      state.pomo.phase = btn.dataset.pomoPhase;
      state.pomo.remainingSec = phaseDurationSec(state.pomo.phase);
      render();
    });
  });

  document.querySelectorAll('[data-pomo-mins]').forEach((btn) => {
    btn.addEventListener('click', () => {
      state.pomo.focusMinutes = Number(btn.dataset.pomoMins);
      state.pomo.remainingSec = state.pomo.focusMinutes * 60;
      render();
    });
  });

  const pomoStartPause = document.getElementById('pomo-start-pause');
  if (pomoStartPause) {
    pomoStartPause.addEventListener('click', () => {
      if (state.pomo.running) pausePomo();
      else startPomo();
    });
  }

  const pomoReset = document.getElementById('pomo-reset');
  if (pomoReset) pomoReset.addEventListener('click', resetPomo);

  const pomoFinishLog = document.getElementById('pomo-finish-log');
  if (pomoFinishLog) {
    pomoFinishLog.addEventListener('click', async () => {
      const targetId = state.selectedLectureId ?? state.pomo.targetLectureId;
      if (targetId == null) return;
      const totalSec = state.pomo.focusMinutes * 60;
      const elapsedSec = Math.max(60, totalSec - state.pomo.remainingSec);
      const elapsedMins = Math.max(1, Math.round(elapsedSec / 60));
      resetPomo();
      await logFocusToLecture(targetId, elapsedMins, state.pomo.sessionTag.trim());
      state.pomo.sessionTag = '';
    });
  }

  const pomoLecSelect = document.getElementById('pomo-lec-select');
  if (pomoLecSelect) {
    pomoLecSelect.addEventListener('change', () => {
      state.pomo.targetLectureId = pomoLecSelect.value ? Number(pomoLecSelect.value) : null;
      render();
    });
  }

  const pomoTagInput = document.getElementById('pomo-tag-input');
  if (pomoTagInput) {
    pomoTagInput.addEventListener('input', () => {
      state.pomo.sessionTag = pomoTagInput.value;
    });
  }

  // ---- Subjects bindings ----
  const emptyAddSubj = document.getElementById('empty-add-subj-btn');
  if (emptyAddSubj) emptyAddSubj.addEventListener('click', () => showSubjectModal(ctx, null));

  document.querySelectorAll('[data-subj-sort]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      await saveSettings({ subjectSort: btn.dataset.subjSort });
      await reload();
    });
  });

  document.querySelectorAll('[data-subject-card]').forEach((card) => {
    card.addEventListener('click', (e) => {
      if (e.target.closest('[data-stop-card]')) return;
      const id = Number(card.dataset.subjectCard);
      if (state.selectionMode) {
        if (state.selectedIds.has(id)) state.selectedIds.delete(id);
        else state.selectedIds.add(id);
        render();
      } else {
        openSubjectDetail(id);
      }
    });
  });

  document.querySelectorAll('[data-subj-edit]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const sub = subjectById(Number(btn.dataset.subjEdit));
      if (sub) showSubjectModal(ctx, sub);
    });
  });

  document.querySelectorAll('[data-subj-del]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const sub = subjectById(Number(btn.dataset.subjDel));
      if (!sub) return;
      showConfirmModal(ctx, str.actionDelete, str.deleteSubjectConfirm(sub.name), str.actionDelete, async () => {
        await deleteSubjectsCascade([sub.id]);
        await reload();
      });
    });
  });

  async function reorderSubject(subjectId, delta) {
    const ordered = sortSubjectsList(state.subjects);
    const idx = ordered.findIndex((x) => x.id === subjectId);
    const swapIdx = idx + delta;
    if (idx < 0 || swapIdx < 0 || swapIdx >= ordered.length) return;
    [ordered[idx], ordered[swapIdx]] = [ordered[swapIdx], ordered[idx]];
    const updated = ordered.map((item, i) => ({ ...item, sortOrder: i }));
    await updateSubjectsBatch(updated);
    await reload();
  }

  document.querySelectorAll('[data-subj-up]').forEach((btn) => {
    btn.addEventListener('click', () => reorderSubject(Number(btn.dataset.subjUp), -1));
  });
  document.querySelectorAll('[data-subj-down]').forEach((btn) => {
    btn.addEventListener('click', () => reorderSubject(Number(btn.dataset.subjDown), 1));
  });

  // ---- Subject Detail & Lecture Card bindings ----
  const subjFlaggedChip = document.getElementById('subj-flagged-chip');
  if (subjFlaggedChip) {
    subjFlaggedChip.addEventListener('click', () => {
      state.flaggedOnlyInSubject = !state.flaggedOnlyInSubject;
      render();
    });
  }

  const clearFlagFilter = document.getElementById('clear-flag-filter-btn');
  if (clearFlagFilter) {
    clearFlagFilter.addEventListener('click', () => {
      state.flaggedOnlyInSubject = false;
      render();
    });
  }

  document.querySelectorAll('[data-lec-sort]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      await saveSettings({ lectureSort: btn.dataset.lecSort });
      await reload();
    });
  });

  document.querySelectorAll('[data-lecture-card]').forEach((card) => {
    card.addEventListener('click', (e) => {
      if (e.target.closest('[data-stop-card]')) return;
      const id = Number(card.dataset.lectureCard);
      if (state.selectionMode) {
        if (state.selectedIds.has(id)) state.selectedIds.delete(id);
        else state.selectedIds.add(id);
        render();
      } else {
        openLectureDetail(id);
      }
    });
  });

  document.querySelectorAll('[data-set-status]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const lec = lectureById(Number(btn.dataset.setStatus));
      if (!lec) return;
      await updateLecture({ ...lec, status: btn.dataset.val });
      await reload();
    });
  });

  document.querySelectorAll('[data-toggle-flag]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const lec = lectureById(Number(btn.dataset.toggleFlag));
      if (!lec) return;
      await updateLecture({ ...lec, isFlagged: !lec.isFlagged });
      await reload();
    });
  });

  // ---- Lecture Detail bindings ----
  const detailFlagBtn = document.getElementById('detail-flag-btn');
  if (detailFlagBtn && state.selectedLectureId != null) {
    detailFlagBtn.addEventListener('click', async () => {
      const lec = lectureById(state.selectedLectureId);
      if (!lec) return;
      await updateLecture({ ...lec, isFlagged: !lec.isFlagged });
      await reload();
    });
  }

  const detailEditBtn = document.getElementById('detail-edit-btn');
  if (detailEditBtn && state.selectedLectureId != null) {
    detailEditBtn.addEventListener('click', () => {
      const lec = lectureById(state.selectedLectureId);
      if (lec) showAddEditLectureModal(ctx, lec, lec.subjectId);
    });
  }

  const detailDeleteBtn = document.getElementById('detail-delete-btn');
  if (detailDeleteBtn && state.selectedLectureId != null) {
    detailDeleteBtn.addEventListener('click', () => {
      const lec = lectureById(state.selectedLectureId);
      if (!lec) return;
      showConfirmModal(ctx, str.actionDelete, `${str.actionDelete} "${lec.name}"?`, str.actionDelete, async () => {
        await deleteLecturesCascade([lec.id]);
        state.selectedLectureId = null;
        await reload();
      });
    });
  }

  const notesInput = document.getElementById('lecture-notes-input');
  if (notesInput && state.selectedLectureId != null) {
    const lectureIdForNotes = state.selectedLectureId;
    const flushNotes = async () => {
      clearTimeout(notesSaveTimer);
      const latest = lectureById(lectureIdForNotes);
      if (!latest) return;
      const nextNotes = notesInput.value;
      if (latest.notes === nextNotes) {
        const el = document.getElementById('notes-save-status');
        if (el) el.textContent = s().savedOffline;
        return;
      }
      latest.notes = nextNotes;
      await updateLecture({ ...latest, notes: nextNotes });
      const el = document.getElementById('notes-save-status');
      if (el) el.textContent = s().savedOffline;
    };
    notesInput.addEventListener('input', () => {
      const statusEl = document.getElementById('notes-save-status');
      if (statusEl) statusEl.textContent = str.savingEllipsis;
      clearTimeout(notesSaveTimer);
      notesSaveTimer = setTimeout(flushNotes, 380);
    });
    notesInput.addEventListener('blur', flushNotes);
  }

  const lecAddMatBtn = document.getElementById('lec-add-mat-btn');
  if (lecAddMatBtn && state.selectedLectureId != null) {
    lecAddMatBtn.addEventListener('click', () => {
      const lec = lectureById(state.selectedLectureId);
      if (lec) showAddMaterialModal(ctx, lec.subjectId, lec.id);
    });
  }

  // ---- Material Tab & Row bindings ----
  document.querySelectorAll('[data-mat-subj-filter]').forEach((btn) => {
    btn.addEventListener('click', () => {
      state.materialFilterSubjectId = btn.dataset.matSubjFilter ? Number(btn.dataset.matSubjFilter) : null;
      render();
    });
  });

  document.querySelectorAll('[data-mat-type-filter]').forEach((btn) => {
    btn.addEventListener('click', () => {
      state.materialFilterType = btn.dataset.matTypeFilter;
      render();
    });
  });

  const resetMatFilters = () => {
    state.materialFilterSubjectId = null;
    state.materialFilterType = 'ALL';
    render();
  };
  const matResetBtn = document.getElementById('mat-reset-filters');
  if (matResetBtn) matResetBtn.addEventListener('click', resetMatFilters);
  const matResetInline = document.getElementById('mat-reset-inline');
  if (matResetInline) matResetInline.addEventListener('click', resetMatFilters);
  const matEmptyAddBtn = document.getElementById('mat-empty-add-btn');
  if (matEmptyAddBtn) {
    matEmptyAddBtn.addEventListener('click', () => showAddMaterialModal(ctx, state.materialFilterSubjectId, null));
  }

  document.querySelectorAll('[data-material-card]').forEach((card) => {
    card.addEventListener('click', (e) => {
      if (e.target.closest('[data-stop-card]')) return;
      const id = Number(card.dataset.materialCard);
      if (state.selectionMode) {
        if (state.selectedIds.has(id)) state.selectedIds.delete(id);
        else state.selectedIds.add(id);
        render();
      } else {
        const mat = state.materials.find((m) => m.id === id);
        if (mat) showMaterialViewerModal(ctx, mat);
      }
    });
  });

  document.querySelectorAll('[data-mat-del]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const mat = state.materials.find((m) => m.id === Number(btn.dataset.matDel));
      if (!mat) return;
      showConfirmModal(ctx, str.actionDelete, `${str.actionDelete} "${mat.title}"?`, str.actionDelete, async () => {
        await deleteMaterialsByIds([mat.id]);
        await reload();
      });
    });
  });
}

// ---- Global File Inputs, History, Visibility & Service Worker ----

function wireGlobalListeners() {
  wireModalBackdropDismiss();

  // Spreadsheet file import (.csv, .xlsx, .xls, .ods, .html, .zip)
  document.getElementById('spreadsheet-file-input').addEventListener('change', async (e) => {
    const file = e.target.files && e.target.files[0];
    if (!file) return;
    state.isImportingFile = true;
    render();
    let importSummary = null;
    try {
      const parsed = await parseSpreadsheetFile(file);
      importSummary = await commitParsedSpreadsheet(parsed, false);
    } catch (err) {
      toast(err.message || 'Could not import spreadsheet');
    } finally {
      state.isImportingFile = false;
      await reload();
      if (importSummary) {
        showImportResultModal(makeCtx(), importSummary);
      }
    }
  });

  // Backup restore (.json)
  document.getElementById('backup-file-input').addEventListener('change', async (e) => {
    const file = e.target.files && e.target.files[0];
    if (!file) return;
    try {
      const text = await file.text();
      await restoreFullBackupJson(text);
      toast(s().msgBackupRestored);
      await reload();
    } catch (err) {
      toast(err.message || 'Invalid backup file');
    }
  });

  // System theme changes
  if (darkMediaQuery.addEventListener) {
    darkMediaQuery.addEventListener('change', () => {
      if (state.settings.themeMode === 'SYSTEM') {
        applyThemeAndLocale();
        render();
      }
    });
  }

  // iOS Safari swipe-back / browser back button
  window.addEventListener('popstate', () => {
    if (state.selectedLectureId != null || state.selectedSubjectId != null) {
      navigateBack();
    }
  });

  // Resync Pomodoro timer immediately when returning from iOS screen lock / background
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') {
      syncPomoWallClock();
    }
  });

  // Register Service Worker for offline iOS PWA support
  if ('serviceWorker' in navigator) {
    window.addEventListener('load', () => {
      navigator.serviceWorker.register('./sw.js').catch(() => {});
    });
  }
}

async function bootstrap() {
  wireGlobalListeners();
  await reload();

  // Auto-sync connected Google Sheet on launch (with 60s cooldown)
  const { driveSheetUrl, driveAutoSync, driveLastSyncMillis } = state.settings;
  if (driveSheetUrl && driveAutoSync !== false) {
    const elapsed = driveLastSyncMillis ? Date.now() - driveLastSyncMillis : Infinity;
    if (elapsed > 60000) {
      syncDriveNow(false);
    }
  }
}

bootstrap();
