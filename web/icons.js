// Crisp static inline SVG icons, HTML escaping, subject color palettes, and study analytics helpers

export function escapeHtml(value) {
  return String(value ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

export const SUBJECT_SWATCHES_LIGHT = [
  '#0D7377', // Clinical Teal
  '#2563EB', // Cobalt Blue
  '#1B8A5A', // Emerald
  '#D97706', // Warm Amber
  '#DC2626', // Crimson
  '#7C3AED', // Indigo Violet
  '#0891B2', // Cyan
  '#DB2777'  // Berry Rose
];

export const SUBJECT_SWATCHES_DARK = [
  '#4FD1C5',
  '#60A5FA',
  '#5BD49C',
  '#FBBF24',
  '#F87171',
  '#A78BFA',
  '#22D3EE',
  '#F472B6'
];

export function getSubjectColor(colorIndex, isDark = false) {
  const palette = isDark ? SUBJECT_SWATCHES_DARK : SUBJECT_SWATCHES_LIGHT;
  const idx = ((Number(colorIndex) || 0) % palette.length + palette.length) % palette.length;
  return palette[idx];
}

export function computeDaysUntilExam(isoDate) {
  if (!isoDate || !/^\d{4}-\d{2}-\d{2}$/.test(isoDate)) return null;
  const [y, m, d] = isoDate.split('-').map(Number);
  const exam = new Date(y, m - 1, d);
  const now = new Date();
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const diffMs = exam.getTime() - today.getTime();
  return Math.round(diffMs / 86400000);
}

export function formatExamDate(isoDate, lang = 'en') {
  if (!isoDate || !/^\d{4}-\d{2}-\d{2}$/.test(isoDate)) return '';
  const [y, m, d] = isoDate.split('-').map(Number);
  const date = new Date(y, m - 1, d);
  try {
    return date.toLocaleDateString(lang === 'ar' ? 'ar-EG' : 'en-US', {
      weekday: 'short',
      month: 'short',
      day: 'numeric',
      year: 'numeric'
    });
  } catch {
    return isoDate;
  }
}

export function formatRelativeSync(millis, s) {
  if (!millis) return s.driveNotSyncedYet;
  const diffSec = Math.max(0, Math.floor((Date.now() - millis) / 1000));
  if (diffSec < 60) return s.driveSyncedJustNow;
  const diffMin = Math.floor(diffSec / 60);
  if (diffMin < 60) {
    return s.lang === 'ar' ? `منذ ${diffMin} دقيقة` : `${diffMin}m ago`;
  }
  const diffHr = Math.floor(diffMin / 60);
  if (diffHr < 24) {
    return s.lang === 'ar' ? `منذ ${diffHr} ساعة` : `${diffHr}h ago`;
  }
  const diffDay = Math.floor(diffHr / 24);
  return s.lang === 'ar' ? `منذ ${diffDay} يوم` : `${diffDay}d ago`;
}

export function countFocusLogs(notes) {
  if (!notes) return 0;
  const matches = String(notes).match(/\[Pomodoro\s+\d+m\]/gi);
  return matches ? matches.length : 0;
}

export function computeSubjectStats(subjectId, lectures, materials) {
  const subLecs = lectures.filter((l) => l.subjectId === subjectId);
  const total = subLecs.length;
  const studied = subLecs.filter((l) => l.status === 'STUDIED').length;
  const revised = subLecs.filter((l) => l.status === 'REVISED').length;
  const notStudied = total - studied - revised;
  const flagged = subLecs.filter((l) => l.isFlagged).length;
  const materialCount = materials.filter((m) => m.subjectId === subjectId).length;
  const studiedPct = total > 0 ? ((studied + revised) / total) * 100 : 0;
  const revisedPct = total > 0 ? (revised / total) * 100 : 0;
  const readiness = total > 0 ? Math.round(((studied * 0.5 + revised) / total) * 100) : 0;
  return { total, notStudied, studied, revised, flagged, materialCount, studiedPct, revisedPct, readiness };
}

// Mirrors Android Today's Focus prioritization:
// 1) Flagged & not revised (NOT_STUDIED before STUDIED, then earliest week)
// 2) NOT_STUDIED (earliest week, then least-done subject)
// 3) STUDIED ready for revision (oldest updatedAt first)
export function computeTodaysFocus(lectures, subjects, limit = 3) {
  if (!lectures.length) return [];
  const subjectProgress = new Map();
  for (const sub of subjects) {
    const subLecs = lectures.filter((l) => l.subjectId === sub.id);
    const done = subLecs.filter((l) => l.status !== 'NOT_STUDIED').length;
    subjectProgress.set(sub.id, subLecs.length > 0 ? done / subLecs.length : 1);
  }

  const picked = [];
  const used = new Set();

  const flaggedUnrevised = lectures
    .filter((l) => l.isFlagged && l.status !== 'REVISED')
    .sort((a, b) => {
      const aRank = a.status === 'NOT_STUDIED' ? 0 : 1;
      const bRank = b.status === 'NOT_STUDIED' ? 0 : 1;
      if (aRank !== bRank) return aRank - bRank;
      if (a.week !== b.week) return a.week - b.week;
      return a.id - b.id;
    });

  for (const lec of flaggedUnrevised) {
    if (picked.length >= limit) break;
    picked.push({ lecture: lec, reason: 'FLAGGED' });
    used.add(lec.id);
  }

  const unstudied = lectures
    .filter((l) => !used.has(l.id) && l.status === 'NOT_STUDIED')
    .sort((a, b) => {
      if (a.week !== b.week) return a.week - b.week;
      const progA = subjectProgress.get(a.subjectId) ?? 1;
      const progB = subjectProgress.get(b.subjectId) ?? 1;
      if (progA !== progB) return progA - progB;
      return a.id - b.id;
    });

  for (const lec of unstudied) {
    if (picked.length >= limit) break;
    picked.push({ lecture: lec, reason: 'NEXT_UP' });
    used.add(lec.id);
  }

  const forRevision = lectures
    .filter((l) => !used.has(l.id) && l.status === 'STUDIED')
    .sort((a, b) => (a.updatedAt || 0) - (b.updatedAt || 0));

  for (const lec of forRevision) {
    if (picked.length >= limit) break;
    picked.push({ lecture: lec, reason: 'REVISE' });
    used.add(lec.id);
  }

  return picked;
}

const ICONS = {
  home: '<path d="M3 10.5L12 3l9 7.5V20a1 1 0 0 1-1 1h-5.5v-6.5h-5V21H4a1 1 0 0 1-1-1v-9.5z"/>',
  subjects: '<path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20"/><path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z"/>',
  progress: '<path d="M3 3v18h18"/><path d="M7 15l4-4 3 3 5-6"/>',
  material: '<path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7z"/>',
  search: '<circle cx="11" cy="11" r="7"/><path d="M21 21l-4.35-4.35"/>',
  sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2v2m0 16v2M4.93 4.93l1.41 1.41m11.32 11.32l1.41 1.41M2 12h2m16 0h2M4.93 19.07l1.41-1.41m11.32-11.32l1.41-1.41"/>',
  moon: '<path d="M21 12.79A9 9 0 1 1 11.21 3a7 7 0 0 0 9.79 9.79z"/>',
  themeAuto: '<circle cx="12" cy="12" r="9"/><path d="M12 3v18"/><path d="M12 7a5 5 0 0 1 0 10" fill="currentColor" stroke="none"/>',
  back: '<path d="M15 18l-6-6 6-6"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  upload: '<path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="17 8 12 3 7 8"/><line x1="12" y1="3" x2="12" y2="15"/>',
  download: '<path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/>',
  edit: '<path d="M12 20h9"/><path d="M16.5 3.5a2.12 2.12 0 1 1 3 3L7 19l-4 1 1-4 12.5-12.5z"/>',
  trash: '<polyline points="3 6 5 6 21 6"/><path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"/><path d="M10 11v6M14 11v6"/><path d="M9 6V4a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2"/>',
  flag: '<path d="M5 3v18"/><path d="M5 4h11l-2 4.5L16 13H5"/>',
  flagFilled: '<path d="M5 3v18" stroke="currentColor" stroke-width="2"/><path d="M5 4h11.5l-2.2 4.5 2.2 4.5H5z" fill="currentColor" stroke="currentColor" stroke-width="1.5"/>',
  check: '<polyline points="20 6 9 17 4 12"/>',
  checkCircle: '<circle cx="12" cy="12" r="9"/><polyline points="9 12 11.2 14.2 15.5 9.8"/>',
  clock: '<circle cx="12" cy="12" r="9"/><polyline points="12 7 12 12 15.5 14"/>',
  calendar: '<rect x="3" y="4" width="18" height="18" rx="3"/><line x1="16" y1="2" x2="16" y2="6"/><line x1="8" y1="2" x2="8" y2="6"/><line x1="3" y1="10" x2="21" y2="10"/>',
  cloud: '<path d="M18 10h-1.26A8 8 0 1 0 9 20h9a5 5 0 0 0 0-10z"/>',
  sync: '<polyline points="23 4 23 10 17 10"/><polyline points="1 20 1 14 7 14"/><path d="M3.51 9a9 9 0 0 1 14.85-3.36L23 10M1 14l4.64 4.36A9 9 0 0 0 20.49 15"/>',
  filePdf: '<path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><path d="M9 15h6M9 11h3"/>',
  image: '<rect x="3" y="3" width="18" height="18" rx="3"/><circle cx="8.5" cy="8.5" r="1.5"/><polyline points="21 15 16 10 5 21"/>',
  link: '<path d="M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71"/><path d="M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71"/>',
  text: '<path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><line x1="8" y1="13" x2="16" y2="13"/><line x1="8" y1="17" x2="13" y2="17"/>',
  chevronRight: '<polyline points="9 18 15 12 9 6"/>',
  chevronDown: '<polyline points="6 9 12 15 18 9"/>',
  chevronUp: '<polyline points="18 15 12 9 6 15"/>',
  close: '<line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/>',
  sort: '<line x1="4" y1="6" x2="20" y2="6"/><line x1="4" y1="12" x2="14" y2="12"/><line x1="4" y1="18" x2="9" y2="18"/>',
  checklist: '<rect x="3" y="5" width="4" height="4" rx="1"/><line x1="11" y1="7" x2="21" y2="7"/><rect x="3" y="15" width="4" height="4" rx="1"/><line x1="11" y1="17" x2="21" y2="17"/>',
  arrowUp: '<line x1="12" y1="19" x2="12" y2="5"/><polyline points="5 12 12 5 19 12"/>',
  arrowDown: '<line x1="12" y1="5" x2="12" y2="19"/><polyline points="19 12 12 19 5 12"/>',
  move: '<path d="M5 12h14"/><polyline points="13 5 20 12 13 19"/>',
  play: '<polygon points="6 4 20 12 6 20 6 4" fill="currentColor" stroke="none"/>',
  pause: '<rect x="6" y="4" width="4" height="16" rx="1" fill="currentColor" stroke="none"/><rect x="14" y="4" width="4" height="16" rx="1" fill="currentColor" stroke="none"/>',
  reset: '<polyline points="1 4 1 10 7 10"/><path d="M3.51 15a9 9 0 1 0 2.13-9.36L1 10"/>',
  sparkle: '<path d="M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9L12 3z"/>',
  backup: '<ellipse cx="12" cy="5" rx="8" ry="3"/><path d="M4 5v6c0 1.66 3.58 3 8 3s8-1.34 8-3V5"/><path d="M4 11v6c0 1.66 3.58 3 8 3s8-1.34 8-3v-6"/>',
  external: '<path d="M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6"/><polyline points="15 3 21 3 21 9"/><line x1="10" y1="14" x2="21" y2="3"/>',
  share: '<path d="M4 12v8a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-8"/><polyline points="16 6 12 2 8 6"/><line x1="12" y1="2" x2="12" y2="15"/>',
  info: '<circle cx="12" cy="12" r="9"/><line x1="12" y1="16" x2="12" y2="12"/><line x1="12" y1="8" x2="12.01" y2="8"/>',
  copy: '<rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>'
};

export function icon(name, size = 20) {
  const body = ICONS[name] || '';
  return `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${body}</svg>`;
}
