// Bottom sheets, dialogs, and in-app PDF/Image/Text/Link viewers for Block Tracker WebApp

import {
  addLecture,
  addMaterial,
  addSubject,
  exportFullBackupJson,
  saveSettings,
  updateLecture,
  updateSubject
} from './db.js';
import { isSafeHttpUrl, normalizeUrl } from './importer.js';
import { escapeHtml, getSubjectColor, icon, SUBJECT_SWATCHES_DARK, SUBJECT_SWATCHES_LIGHT } from './icons.js';

let activeOnClose = null;

export function closeModal() {
  const backdrop = document.getElementById('modal-backdrop');
  const sheet = document.getElementById('modal-sheet');
  if (typeof activeOnClose === 'function') {
    try {
      activeOnClose();
    } catch {
      // ignore cleanup errors
    }
    activeOnClose = null;
  }
  backdrop.classList.add('hidden');
  sheet.innerHTML = '';
}

export function openModal(innerHtml, onMount, onClose) {
  closeModal();
  const backdrop = document.getElementById('modal-backdrop');
  const sheet = document.getElementById('modal-sheet');
  sheet.innerHTML = `<div class="sheet-handle"></div>${innerHtml}`;
  backdrop.classList.remove('hidden');
  activeOnClose = onClose || null;
  if (typeof onMount === 'function') onMount(sheet);
}

export function wireModalBackdropDismiss() {
  const backdrop = document.getElementById('modal-backdrop');
  backdrop.addEventListener('click', (e) => {
    if (e.target === backdrop) closeModal();
  });
}

// 1. Exam Countdown Sheet
export function showExamCountdownModal(ctx) {
  const { s, state } = ctx;
  openModal(
    `
    <h2 class="sheet-title">${escapeHtml(s.examCountdownDialogTitle)}</h2>
    <form id="exam-form" class="col" style="gap:12px;">
      <div>
        <label class="field-label" for="exam-title-input">${escapeHtml(s.examTitleLabel)}</label>
        <input id="exam-title-input" class="input" type="text" maxlength="80"
          placeholder="${escapeHtml(s.examTitlePlaceholder)}"
          value="${escapeHtml(state.settings.examTitle || '')}" />
      </div>
      <div>
        <label class="field-label" for="exam-date-input">${escapeHtml(s.examDateLabel)}</label>
        <input id="exam-date-input" class="input" type="date" value="${escapeHtml(state.settings.examDateIso || '')}" />
      </div>
      ${state.settings.examDateIso ? `
        <button type="button" id="clear-exam-btn" class="btn-text danger" style="align-self:flex-start;padding-inline:0;">
          ${icon('trash', 16)} ${escapeHtml(s.clearExamDate)}
        </button>
      ` : ''}
      <div class="sheet-actions">
        <button type="button" class="btn-text" data-close>${escapeHtml(s.actionCancel)}</button>
        <button type="submit" class="btn-primary">${escapeHtml(s.actionSave)}</button>
      </div>
    </form>
    `,
    (sheet) => {
      sheet.querySelector('[data-close]').addEventListener('click', closeModal);
      const clearBtn = sheet.querySelector('#clear-exam-btn');
      if (clearBtn) {
        clearBtn.addEventListener('click', async () => {
          await saveSettings({ examDateIso: '' });
          closeModal();
          await ctx.reload();
        });
      }
      sheet.querySelector('#exam-form').addEventListener('submit', async (e) => {
        e.preventDefault();
        const title = sheet.querySelector('#exam-title-input').value.trim() || s.defaultExamTitle;
        const examDateIso = sheet.querySelector('#exam-date-input').value.trim();
        await saveSettings({ examTitle: title, examDateIso });
        closeModal();
        await ctx.reload();
      });
    }
  );
}

// 2. Add / Edit Lecture Sheet
export function showAddEditLectureModal(ctx, editingLecture = null, defaultSubjectId = null) {
  const { s, state } = ctx;
  const isEdit = Boolean(editingLecture);
  const subjects = [...state.subjects].sort((a, b) => a.name.localeCompare(b.name));
  const initialSubjectId = editingLecture
    ? editingLecture.subjectId
    : (defaultSubjectId ?? (subjects[0] ? subjects[0].id : '__new__'));

  const optionsHtml = subjects
    .map((sub) => `<option value="${sub.id}" ${sub.id === initialSubjectId ? 'selected' : ''}>${escapeHtml(sub.name)}</option>`)
    .join('') + `<option value="__new__" ${initialSubjectId === '__new__' ? 'selected' : ''}>${escapeHtml(s.newSubjectOption)}</option>`;

  const curType = editingLecture ? editingLecture.type : 'LECTURE';
  const curStatus = editingLecture ? editingLecture.status : 'NOT_STUDIED';

  openModal(
    `
    <h2 class="sheet-title">${escapeHtml(isEdit ? s.editLecture : s.addLecture)}</h2>
    <form id="lec-form" class="col" style="gap:12px;">
      <div>
        <label class="field-label" for="lec-name">${escapeHtml(s.lectureNameLabel)}</label>
        <input id="lec-name" class="input" type="text" required maxlength="160"
          placeholder="${escapeHtml(s.lectureNamePlaceholder)}"
          value="${escapeHtml(editingLecture ? editingLecture.name : '')}" />
      </div>
      <div>
        <label class="field-label" for="lec-subject">${escapeHtml(s.subjectLabel)}</label>
        <select id="lec-subject" class="select">${optionsHtml}</select>
      </div>
      <div id="new-subj-wrap" class="${initialSubjectId === '__new__' ? '' : 'hidden'}">
        <label class="field-label" for="lec-new-subj">${escapeHtml(s.newSubjectPlaceholder)}</label>
        <input id="lec-new-subj" class="input" type="text" maxlength="80" placeholder="${escapeHtml(s.newSubjectPlaceholder)}" />
      </div>
      <div class="row" style="gap:10px;">
        <div class="flex-1">
          <label class="field-label" for="lec-week">${escapeHtml(s.weekLabel)}</label>
          <input id="lec-week" class="input" type="number" min="1" max="52" value="${editingLecture ? editingLecture.week : 1}" />
        </div>
        <div class="flex-1">
          <label class="field-label" for="lec-day">${escapeHtml(s.dayLabel)}</label>
          <input id="lec-day" class="input" type="text" maxlength="32"
            placeholder="${escapeHtml(s.dayPlaceholder)}"
            value="${escapeHtml(editingLecture ? editingLecture.day : '')}" />
        </div>
      </div>
      <div>
        <span class="field-label">${escapeHtml(s.typeLabel)}</span>
        <div class="phase-tabs" style="grid-template-columns:repeat(2,1fr);margin-bottom:0;">
          <button type="button" class="phase-tab ${curType === 'LECTURE' ? 'active' : ''}" data-type="LECTURE">${escapeHtml(s.typeLecture)}</button>
          <button type="button" class="phase-tab ${curType === 'LAB' ? 'active' : ''}" data-type="LAB">${escapeHtml(s.typeLab)}</button>
        </div>
      </div>
      <div>
        <span class="field-label">${escapeHtml(s.statusLabel)}</span>
        <div class="status-selector">
          <button type="button" class="status-btn ${curStatus === 'NOT_STUDIED' ? 'active-not-studied' : ''}" data-status="NOT_STUDIED">${escapeHtml(s.statusNotStudied)}</button>
          <button type="button" class="status-btn ${curStatus === 'STUDIED' ? 'active-studied' : ''}" data-status="STUDIED">${escapeHtml(s.statusStudied)}</button>
          <button type="button" class="status-btn ${curStatus === 'REVISED' ? 'active-revised' : ''}" data-status="REVISED">${escapeHtml(s.statusRevised)}</button>
        </div>
      </div>
      <div class="sheet-actions">
        <button type="button" class="btn-text" data-close>${escapeHtml(s.actionCancel)}</button>
        <button type="submit" class="btn-primary">${escapeHtml(s.actionSave)}</button>
      </div>
    </form>
    `,
    (sheet) => {
      let chosenType = curType;
      let chosenStatus = curStatus;

      sheet.querySelector('[data-close]').addEventListener('click', closeModal);
      const subjSel = sheet.querySelector('#lec-subject');
      const newSubjWrap = sheet.querySelector('#new-subj-wrap');
      subjSel.addEventListener('change', () => {
        newSubjWrap.classList.toggle('hidden', subjSel.value !== '__new__');
      });

      sheet.querySelectorAll('[data-type]').forEach((btn) => {
        btn.addEventListener('click', () => {
          chosenType = btn.dataset.type;
          sheet.querySelectorAll('[data-type]').forEach((b) => b.classList.toggle('active', b === btn));
        });
      });

      sheet.querySelectorAll('[data-status]').forEach((btn) => {
        btn.addEventListener('click', () => {
          chosenStatus = btn.dataset.status;
          sheet.querySelectorAll('[data-status]').forEach((b) => {
            b.className = 'status-btn';
            if (b === btn) {
              b.classList.add(
                chosenStatus === 'NOT_STUDIED' ? 'active-not-studied'
                  : chosenStatus === 'STUDIED' ? 'active-studied' : 'active-revised'
              );
            }
          });
        });
      });

      sheet.querySelector('#lec-form').addEventListener('submit', async (e) => {
        e.preventDefault();
        const name = sheet.querySelector('#lec-name').value.trim();
        if (!name) return;

        let subjectId;
        if (subjSel.value === '__new__') {
          const newName = sheet.querySelector('#lec-new-subj').value.trim();
          if (!newName) {
            sheet.querySelector('#lec-new-subj').focus();
            return;
          }
          const existing = state.subjects.find((x) => x.name.trim().toLowerCase() === newName.toLowerCase());
          if (existing) {
            subjectId = existing.id;
          } else {
            const nextOrder = state.subjects.reduce((m, x) => Math.max(m, x.sortOrder || 0), -1) + 1;
            subjectId = await addSubject({
              name: newName,
              colorIndex: state.subjects.length % 8,
              sortOrder: nextOrder
            });
          }
        } else {
          subjectId = Number(subjSel.value);
        }

        const week = Math.max(1, Math.min(52, parseInt(sheet.querySelector('#lec-week').value, 10) || 1));
        const day = sheet.querySelector('#lec-day').value.trim();

        if (isEdit) {
          await updateLecture({
            ...editingLecture,
            subjectId,
            name,
            week,
            day,
            type: chosenType,
            status: chosenStatus
          });
        } else {
          await addLecture({
            subjectId,
            name,
            week,
            day,
            type: chosenType,
            status: chosenStatus
          });
        }
        closeModal();
        await ctx.reload();
      });
    }
  );
}

// 3. Add / Rename Subject Sheet
export function showSubjectModal(ctx, editingSubject = null) {
  const { s, state, isDark } = ctx;
  const isEdit = Boolean(editingSubject);
  const swatches = isDark ? SUBJECT_SWATCHES_DARK : SUBJECT_SWATCHES_LIGHT;
  let chosenColor = editingSubject ? (editingSubject.colorIndex || 0) : (state.subjects.length % swatches.length);

  openModal(
    `
    <h2 class="sheet-title">${escapeHtml(isEdit ? s.renameSubject : s.addSubject)}</h2>
    <form id="subj-form" class="col" style="gap:14px;">
      <div>
        <label class="field-label" for="subj-name">${escapeHtml(s.subjectNameLabel)}</label>
        <input id="subj-name" class="input" type="text" required maxlength="80"
          value="${escapeHtml(editingSubject ? editingSubject.name : '')}" />
      </div>
      <div>
        <span class="field-label">${escapeHtml(s.subjectColorLabel)}</span>
        <div class="swatch-row">
          ${swatches.map((hex, idx) => `
            <button type="button" class="swatch-btn ${idx === chosenColor ? 'active' : ''}"
              data-color="${idx}" style="background:${hex};" aria-label="Color ${idx + 1}"></button>
          `).join('')}
        </div>
      </div>
      <div class="sheet-actions">
        <button type="button" class="btn-text" data-close>${escapeHtml(s.actionCancel)}</button>
        <button type="submit" class="btn-primary">${escapeHtml(s.actionSave)}</button>
      </div>
    </form>
    `,
    (sheet) => {
      sheet.querySelector('[data-close]').addEventListener('click', closeModal);
      sheet.querySelectorAll('[data-color]').forEach((btn) => {
        btn.addEventListener('click', () => {
          chosenColor = Number(btn.dataset.color);
          sheet.querySelectorAll('[data-color]').forEach((b) => b.classList.toggle('active', b === btn));
        });
      });
      sheet.querySelector('#subj-form').addEventListener('submit', async (e) => {
        e.preventDefault();
        const name = sheet.querySelector('#subj-name').value.trim();
        if (!name) return;
        if (isEdit) {
          await updateSubject({ ...editingSubject, name, colorIndex: chosenColor });
        } else {
          const nextOrder = state.subjects.reduce((m, x) => Math.max(m, x.sortOrder || 0), -1) + 1;
          await addSubject({ name, colorIndex: chosenColor, sortOrder: nextOrder });
        }
        closeModal();
        await ctx.reload();
      });
    }
  );
}

// 4. Add Material Sheet (PDF / Image saved offline in IndexedDB as Blob, Link, or Text note)
export function showAddMaterialModal(ctx, defaultSubjectId = null, defaultLectureId = null) {
  const { s, state } = ctx;
  const subjects = [...state.subjects].sort((a, b) => a.name.localeCompare(b.name));
  if (subjects.length === 0) {
    ctx.toast(s.emptySubjectsSubtitle);
    return;
  }

  let selectedType = 'LINK';
  const initialSubjectId = defaultSubjectId ?? subjects[0].id;

  function renderLectureOptions(subjId, selLecId) {
    const lecs = state.lectures
      .filter((l) => l.subjectId === subjId)
      .sort((a, b) => a.week - b.week || a.name.localeCompare(b.name));
    return `<option value="">${escapeHtml(s.actionNone)}</option>` + lecs
      .map((l) => `<option value="${l.id}" ${l.id === selLecId ? 'selected' : ''}>${escapeHtml(`W${l.week} · ${l.name}`)}</option>`)
      .join('');
  }

  openModal(
    `
    <h2 class="sheet-title">${escapeHtml(s.addMaterial)}</h2>
    <form id="mat-form" class="col" style="gap:12px;">
      <div class="phase-tabs" style="grid-template-columns:repeat(4,1fr);margin-bottom:0;">
        <button type="button" class="phase-tab" data-mtype="PDF">${escapeHtml(s.materialPdf)}</button>
        <button type="button" class="phase-tab" data-mtype="IMAGE">${escapeHtml(s.materialImage)}</button>
        <button type="button" class="phase-tab active" data-mtype="LINK">${escapeHtml(s.materialLink)}</button>
        <button type="button" class="phase-tab" data-mtype="TEXT">${escapeHtml(s.materialText)}</button>
      </div>
      <div>
        <label class="field-label" for="mat-subject">${escapeHtml(s.subjectLabel)}</label>
        <select id="mat-subject" class="select">
          ${subjects.map((sub) => `<option value="${sub.id}" ${sub.id === initialSubjectId ? 'selected' : ''}>${escapeHtml(sub.name)}</option>`).join('')}
        </select>
      </div>
      <div>
        <label class="field-label" for="mat-lecture">${escapeHtml(s.typeLecture)}</label>
        <select id="mat-lecture" class="select">${renderLectureOptions(initialSubjectId, defaultLectureId)}</select>
      </div>
      <div>
        <label class="field-label" for="mat-title">${escapeHtml(s.materialTitleLabel)}</label>
        <input id="mat-title" class="input" type="text" maxlength="160" placeholder="${escapeHtml(s.materialTitleLabel)}" />
      </div>
      <div id="mat-link-field">
        <label class="field-label" for="mat-url">${escapeHtml(s.materialUrlLabel)}</label>
        <input id="mat-url" class="input" type="url" placeholder="https://…" />
      </div>
      <div id="mat-text-field" class="hidden">
        <label class="field-label" for="mat-text">${escapeHtml(s.materialTextLabel)}</label>
        <textarea id="mat-text" class="textarea" placeholder="${escapeHtml(s.materialTextLabel)}"></textarea>
      </div>
      <div id="mat-file-field" class="hidden">
        <label class="field-label" for="mat-file">${escapeHtml(s.materialFileLabel)}</label>
        <input id="mat-file" class="input" type="file" accept="application/pdf,.pdf" />
      </div>
      <div class="sheet-actions">
        <button type="button" class="btn-text" data-close>${escapeHtml(s.actionCancel)}</button>
        <button type="submit" class="btn-primary">${escapeHtml(s.actionSave)}</button>
      </div>
    </form>
    `,
    (sheet) => {
      sheet.querySelector('[data-close]').addEventListener('click', closeModal);
      const subjSel = sheet.querySelector('#mat-subject');
      const lecSel = sheet.querySelector('#mat-lecture');
      const linkField = sheet.querySelector('#mat-link-field');
      const textField = sheet.querySelector('#mat-text-field');
      const fileField = sheet.querySelector('#mat-file-field');
      const fileInput = sheet.querySelector('#mat-file');
      const titleInput = sheet.querySelector('#mat-title');

      subjSel.addEventListener('change', () => {
        lecSel.innerHTML = renderLectureOptions(Number(subjSel.value), null);
      });

      fileInput.addEventListener('change', () => {
        const f = fileInput.files && fileInput.files[0];
        if (f && !titleInput.value.trim()) {
          titleInput.value = f.name.replace(/\.[^.]+$/, '');
        }
      });

      function updateTypeFields() {
        linkField.classList.toggle('hidden', selectedType !== 'LINK');
        textField.classList.toggle('hidden', selectedType !== 'TEXT');
        fileField.classList.toggle('hidden', selectedType !== 'PDF' && selectedType !== 'IMAGE');
        fileInput.accept = selectedType === 'PDF' ? 'application/pdf,.pdf' : 'image/*';
      }

      sheet.querySelectorAll('[data-mtype]').forEach((btn) => {
        btn.addEventListener('click', () => {
          selectedType = btn.dataset.mtype;
          sheet.querySelectorAll('[data-mtype]').forEach((b) => b.classList.toggle('active', b === btn));
          updateTypeFields();
        });
      });

      sheet.querySelector('#mat-form').addEventListener('submit', async (e) => {
        e.preventDefault();
        const subjectId = Number(subjSel.value);
        const lectureId = lecSel.value ? Number(lecSel.value) : null;
        let title = titleInput.value.trim();

        if (selectedType === 'LINK') {
          const validUrl = normalizeUrl(sheet.querySelector('#mat-url').value);
          if (!validUrl) {
            ctx.toast('Please enter a valid http/https URL.');
            return;
          }
          if (!title) title = validUrl;
          await addMaterial({ subjectId, lectureId, title, type: 'LINK', content: validUrl });
        } else if (selectedType === 'TEXT') {
          const text = sheet.querySelector('#mat-text').value.trim();
          if (!text) return;
          if (!title) title = text.slice(0, 48);
          await addMaterial({ subjectId, lectureId, title, type: 'TEXT', content: text });
        } else {
          const file = fileInput.files && fileInput.files[0];
          if (!file) {
            ctx.toast('Please choose a file first.');
            return;
          }
          if (!title) title = file.name;
          await addMaterial({
            subjectId,
            lectureId,
            title,
            type: selectedType,
            content: file.name,
            blob: file,
            fileName: file.name,
            mimeType: file.type || (selectedType === 'PDF' ? 'application/pdf' : 'image/jpeg')
          });
        }

        closeModal();
        await ctx.reload();
      });
    }
  );
}

// 5. Google Sheets Auto-Sync Config Sheet
export function showDriveSyncModal(ctx) {
  const { s, state } = ctx;
  let autoSync = state.settings.driveAutoSync !== false;

  openModal(
    `
    <h2 class="sheet-title">${escapeHtml(s.driveSyncTitle)}</h2>
    <p class="muted" style="font-size:13px;line-height:1.45;margin:0 0 14px;">${escapeHtml(s.driveInstructions)}</p>
    <form id="drive-form" class="col" style="gap:12px;">
      <div>
        <label class="field-label" for="drive-url">${escapeHtml(s.driveLinkLabel)}</label>
        <input id="drive-url" class="input" type="url" required
          placeholder="https://docs.google.com/spreadsheets/d/…"
          value="${escapeHtml(state.settings.driveSheetUrl || '')}" />
      </div>
      <div>
        <label class="field-label" for="drive-label">${escapeHtml(s.driveLabelOptional)}</label>
        <input id="drive-label" class="input" type="text" maxlength="80"
          placeholder="${escapeHtml(s.driveLabelPlaceholder)}"
          value="${escapeHtml(state.settings.driveSheetLabel || '')}" />
      </div>
      <div class="switch-row">
        <span style="font-size:14px;font-weight:500;">${escapeHtml(s.driveAutoUpdate)}</span>
        <button type="button" id="drive-auto-toggle" class="toggle-switch ${autoSync ? 'on' : ''}" role="switch" aria-checked="${autoSync}"></button>
      </div>
      <div class="sheet-actions" style="justify-content:space-between;">
        ${state.settings.driveSheetUrl ? `
          <button type="button" id="drive-disconnect-btn" class="btn-text danger">${escapeHtml(s.driveDisconnect)}</button>
        ` : '<span></span>'}
        <div class="row">
          <button type="button" class="btn-text" data-close>${escapeHtml(s.actionCancel)}</button>
          <button type="submit" class="btn-primary">${escapeHtml(s.driveConnect)}</button>
        </div>
      </div>
    </form>
    `,
    (sheet) => {
      sheet.querySelector('[data-close]').addEventListener('click', closeModal);
      const toggleBtn = sheet.querySelector('#drive-auto-toggle');
      toggleBtn.addEventListener('click', () => {
        autoSync = !autoSync;
        toggleBtn.classList.toggle('on', autoSync);
        toggleBtn.setAttribute('aria-checked', String(autoSync));
      });
      const disconnectBtn = sheet.querySelector('#drive-disconnect-btn');
      if (disconnectBtn) {
        disconnectBtn.addEventListener('click', async () => {
          await saveSettings({
            driveSheetUrl: '',
            driveSheetLabel: '',
            driveLastSyncMillis: null,
            driveLastSyncError: null
          });
          closeModal();
          await ctx.reload();
        });
      }
      sheet.querySelector('#drive-form').addEventListener('submit', async (e) => {
        e.preventDefault();
        const url = sheet.querySelector('#drive-url').value.trim();
        const label = sheet.querySelector('#drive-label').value.trim();
        if (!url) return;
        await saveSettings({
          driveSheetUrl: url,
          driveSheetLabel: label,
          driveAutoSync: autoSync,
          driveLastSyncError: null
        });
        closeModal();
        await ctx.reload();
        await ctx.syncDriveNow(true);
      });
    }
  );
}

// 6. Backup & Restore Sheet
export function showBackupModal(ctx) {
  const { s } = ctx;
  openModal(
    `
    <h2 class="sheet-title">${escapeHtml(s.backupRestoreTitle)}</h2>
    <p class="muted" style="font-size:13.5px;line-height:1.5;margin:0 0 16px;">${escapeHtml(s.backupHint)}</p>
    <div class="col" style="gap:10px;">
      <button type="button" id="export-backup-btn" class="btn-primary" style="width:100%;">
        ${icon('download', 18)} ${escapeHtml(s.exportBackup)}
      </button>
      <button type="button" id="import-backup-btn" class="btn-outline" style="width:100%;">
        ${icon('upload', 18)} ${escapeHtml(s.importBackup)}
      </button>
    </div>
    <div class="sheet-actions">
      <button type="button" class="btn-text" data-close>${escapeHtml(s.actionClose)}</button>
    </div>
    `,
    (sheet) => {
      sheet.querySelector('[data-close]').addEventListener('click', closeModal);
      sheet.querySelector('#export-backup-btn').addEventListener('click', async () => {
        try {
          const json = await exportFullBackupJson();
          const blob = new Blob([json], { type: 'application/json' });
          const url = URL.createObjectURL(blob);
          const a = document.createElement('a');
          const stamp = new Date().toISOString().slice(0, 10);
          a.href = url;
          a.download = `block-tracker-backup-${stamp}.json`;
          document.body.appendChild(a);
          a.click();
          document.body.removeChild(a);
          setTimeout(() => URL.revokeObjectURL(url), 4000);
          ctx.toast(s.msgBackupExported);
          closeModal();
        } catch (err) {
          ctx.toast(err.message || 'Export failed');
        }
      });
      sheet.querySelector('#import-backup-btn').addEventListener('click', () => {
        closeModal();
        const input = document.getElementById('backup-file-input');
        input.value = '';
        input.click();
      });
    }
  );
}

// 7. In-App Material Viewer (PDF / Image / Text / External Link)
export function showMaterialViewerModal(ctx, material) {
  const { s } = ctx;
  if (material.type === 'LINK') {
    if (isSafeHttpUrl(material.content)) {
      window.open(material.content, '_blank', 'noopener,noreferrer');
    } else {
      ctx.toast('Invalid link URL');
    }
    return;
  }

  let objectUrl = null;
  if (material.blob instanceof Blob) {
    objectUrl = URL.createObjectURL(material.blob);
  }

  let bodyHtml = '';
  if (material.type === 'TEXT') {
    bodyHtml = `
      <div class="card" style="white-space:pre-wrap;line-height:1.55;font-size:14.5px;max-height:60dvh;overflow-y:auto;">
        ${escapeHtml(material.content || '')}
      </div>
    `;
  } else if (material.type === 'IMAGE' && objectUrl) {
    bodyHtml = `
      <img class="viewer-img" src="${objectUrl}" alt="${escapeHtml(material.title)}" />
      <div class="sheet-actions" style="justify-content:space-between;">
        <a class="btn-tonal" href="${objectUrl}" download="${escapeHtml(material.fileName || 'image')}" target="_blank" rel="noopener">
          ${icon('download', 16)} ${escapeHtml(s.openFile)}
        </a>
        <button type="button" class="btn-text" data-close>${escapeHtml(s.actionClose)}</button>
      </div>
    `;
  } else if (material.type === 'PDF' && objectUrl) {
    bodyHtml = `
      <iframe class="viewer-frame" src="${objectUrl}" title="${escapeHtml(material.title)}"></iframe>
      <div class="sheet-actions" style="justify-content:space-between;">
        <a class="btn-primary" href="${objectUrl}" target="_blank" rel="noopener" style="text-decoration:none;">
          ${icon('external', 16)} ${escapeHtml(s.openFile)}
        </a>
        <button type="button" class="btn-text" data-close>${escapeHtml(s.actionClose)}</button>
      </div>
    `;
  } else {
    bodyHtml = `<p class="muted">${escapeHtml(material.content || '')}</p>`;
  }

  const needsFooter = material.type === 'TEXT' || !objectUrl;
  openModal(
    `
    <h2 class="sheet-title">${escapeHtml(material.title)}</h2>
    ${bodyHtml}
    ${needsFooter ? `<div class="sheet-actions"><button type="button" class="btn-text" data-close>${escapeHtml(s.actionClose)}</button></div>` : ''}
    `,
    (sheet) => {
      const closeBtn = sheet.querySelector('[data-close]');
      if (closeBtn) closeBtn.addEventListener('click', closeModal);
    },
    () => {
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    }
  );
}

// 8. Bulk Move Lectures to Subject Sheet
export function showBulkMoveModal(ctx, onConfirmSubjectId) {
  const { s, state, isDark } = ctx;
  const subjects = [...state.subjects].sort((a, b) => a.name.localeCompare(b.name));
  openModal(
    `
    <h2 class="sheet-title">${escapeHtml(s.actionMove)}</h2>
    <div class="col" style="gap:8px;">
      ${subjects.map((sub) => `
        <button type="button" class="card clickable row" data-move-subj="${sub.id}" style="padding:13px 14px;text-align:start;">
          <span class="dot" style="background:${getSubjectColor(sub.colorIndex, isDark)};"></span>
          <span class="flex-1" style="font-weight:600;font-size:15px;">${escapeHtml(sub.name)}</span>
          ${icon('chevronRight', 18)}
        </button>
      `).join('')}
    </div>
    <div class="sheet-actions">
      <button type="button" class="btn-text" data-close>${escapeHtml(s.actionCancel)}</button>
    </div>
    `,
    (sheet) => {
      sheet.querySelector('[data-close]').addEventListener('click', closeModal);
      sheet.querySelectorAll('[data-move-subj]').forEach((btn) => {
        btn.addEventListener('click', async () => {
          const targetId = Number(btn.dataset.moveSubj);
          closeModal();
          await onConfirmSubjectId(targetId);
        });
      });
    }
  );
}

// 9. Confirmation Dialog
export function showConfirmModal(ctx, title, message, confirmLabel, onConfirm) {
  const { s } = ctx;
  openModal(
    `
    <h2 class="sheet-title">${escapeHtml(title)}</h2>
    <p class="muted" style="font-size:14.5px;line-height:1.5;margin:0;">${escapeHtml(message)}</p>
    <div class="sheet-actions">
      <button type="button" class="btn-text" data-close>${escapeHtml(s.actionCancel)}</button>
      <button type="button" id="confirm-ok-btn" class="btn-danger">${escapeHtml(confirmLabel)}</button>
    </div>
    `,
    (sheet) => {
      sheet.querySelector('[data-close]').addEventListener('click', closeModal);
      sheet.querySelector('#confirm-ok-btn').addEventListener('click', async () => {
        closeModal();
        await onConfirm();
      });
    }
  );
}
