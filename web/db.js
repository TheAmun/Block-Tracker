// Durable IndexedDB Persistence for Block Tracker WebApp (iOS Safari & PWA safe)

const DB_NAME = 'BlockTrackerDB';
const DB_VERSION = 1;

export const DEFAULT_SETTINGS = {
  id: 'app_settings',
  examTitle: 'Block Exam',
  examDateIso: '', // YYYY-MM-DD
  themeMode: 'SYSTEM', // SYSTEM | LIGHT | DARK
  appLanguage: 'en', // en | ar
  lectureSort: 'WEEK', // WEEK | SUBJECT | NAME | LEAST_DONE
  subjectSort: 'CUSTOM', // CUSTOM | NAME | LEAST_DONE | MOST_DONE
  driveSheetUrl: '',
  driveSheetLabel: '',
  driveAutoSync: true,
  driveLastSyncMillis: null,
  driveLastSyncError: null,
  dismissedIosTip: false
};

let dbPromise = null;

export function openDatabase() {
  if (dbPromise) return dbPromise;
  dbPromise = new Promise((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = (e) => {
      const db = e.target.result;
      if (!db.objectStoreNames.contains('subjects')) {
        db.createObjectStore('subjects', { keyPath: 'id', autoIncrement: true });
      }
      if (!db.objectStoreNames.contains('lectures')) {
        const lecStore = db.createObjectStore('lectures', { keyPath: 'id', autoIncrement: true });
        lecStore.createIndex('subjectId', 'subjectId', { unique: false });
      }
      if (!db.objectStoreNames.contains('materials')) {
        const matStore = db.createObjectStore('materials', { keyPath: 'id', autoIncrement: true });
        matStore.createIndex('subjectId', 'subjectId', { unique: false });
        matStore.createIndex('lectureId', 'lectureId', { unique: false });
      }
      if (!db.objectStoreNames.contains('settings')) {
        db.createObjectStore('settings', { keyPath: 'id' });
      }
    };
    req.onsuccess = () => {
      // Request durable persistent storage on iOS/modern browsers
      if (navigator.storage && navigator.storage.persist) {
        navigator.storage.persist().catch(() => {});
      }
      resolve(req.result);
    };
    req.onerror = () => reject(req.error);
  });
  return dbPromise;
}

function txDone(tx) {
  return new Promise((resolve, reject) => {
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
    tx.onabort = () => reject(tx.error);
  });
}

function reqPromise(req) {
  return new Promise((resolve, reject) => {
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

export async function loadAllData() {
  const db = await openDatabase();
  const tx = db.transaction(['subjects', 'lectures', 'materials', 'settings'], 'readonly');
  const [subjects, lectures, materials, rawSettings] = await Promise.all([
    reqPromise(tx.objectStore('subjects').getAll()),
    reqPromise(tx.objectStore('lectures').getAll()),
    reqPromise(tx.objectStore('materials').getAll()),
    reqPromise(tx.objectStore('settings').get('app_settings'))
  ]);
  const settings = { ...DEFAULT_SETTINGS, ...(rawSettings || {}) };
  return { subjects, lectures, materials, settings };
}

export async function saveSettings(partial) {
  const db = await openDatabase();
  const tx = db.transaction('settings', 'readwrite');
  const store = tx.objectStore('settings');
  const current = (await reqPromise(store.get('app_settings'))) || { ...DEFAULT_SETTINGS };
  const merged = { ...DEFAULT_SETTINGS, ...current, ...partial, id: 'app_settings' };
  store.put(merged);
  await txDone(tx);
  return merged;
}

// ---- Subjects ----

export async function addSubject({ name, colorIndex, sortOrder }) {
  const db = await openDatabase();
  const tx = db.transaction('subjects', 'readwrite');
  const id = await reqPromise(
    tx.objectStore('subjects').add({
      name: name.trim(),
      colorIndex: colorIndex ?? 0,
      sortOrder: sortOrder ?? 0,
      createdAt: Date.now()
    })
  );
  await txDone(tx);
  return id;
}

export async function updateSubject(subject) {
  const db = await openDatabase();
  const tx = db.transaction('subjects', 'readwrite');
  tx.objectStore('subjects').put(subject);
  await txDone(tx);
}

export async function updateSubjectsBatch(subjects) {
  const db = await openDatabase();
  const tx = db.transaction('subjects', 'readwrite');
  const store = tx.objectStore('subjects');
  for (const s of subjects) store.put(s);
  await txDone(tx);
}

export async function deleteSubjectsCascade(subjectIds) {
  const idSet = new Set(subjectIds);
  const db = await openDatabase();
  const tx = db.transaction(['subjects', 'lectures', 'materials'], 'readwrite');
  const subjStore = tx.objectStore('subjects');
  const lecStore = tx.objectStore('lectures');
  const matStore = tx.objectStore('materials');

  const [allLectures, allMaterials] = await Promise.all([
    reqPromise(lecStore.getAll()),
    reqPromise(matStore.getAll())
  ]);

  for (const id of idSet) subjStore.delete(id);
  for (const lec of allLectures) {
    if (idSet.has(lec.subjectId)) lecStore.delete(lec.id);
  }
  for (const mat of allMaterials) {
    if (idSet.has(mat.subjectId)) matStore.delete(mat.id);
  }
  await txDone(tx);
}

// ---- Lectures ----

export async function addLecture(lecture) {
  const db = await openDatabase();
  const tx = db.transaction('lectures', 'readwrite');
  const now = Date.now();
  const id = await reqPromise(
    tx.objectStore('lectures').add({
      subjectId: lecture.subjectId,
      name: lecture.name.trim(),
      week: Math.max(1, Math.min(52, Number(lecture.week) || 1)),
      day: (lecture.day || '').trim(),
      type: lecture.type || 'LECTURE',
      status: lecture.status || 'NOT_STUDIED',
      notes: lecture.notes || '',
      isFlagged: Boolean(lecture.isFlagged),
      driveRowIndex: lecture.driveRowIndex ?? null,
      createdAt: now,
      updatedAt: now
    })
  );
  await txDone(tx);
  return id;
}

export async function updateLecture(lecture) {
  const db = await openDatabase();
  const tx = db.transaction('lectures', 'readwrite');
  tx.objectStore('lectures').put({ ...lecture, updatedAt: Date.now() });
  await txDone(tx);
}

export async function updateLecturesBatch(lectures) {
  const db = await openDatabase();
  const tx = db.transaction('lectures', 'readwrite');
  const store = tx.objectStore('lectures');
  for (const lec of lectures) store.put(lec);
  await txDone(tx);
}

export async function deleteLecturesCascade(lectureIds) {
  const idSet = new Set(lectureIds);
  const db = await openDatabase();
  const tx = db.transaction(['lectures', 'materials'], 'readwrite');
  const lecStore = tx.objectStore('lectures');
  const matStore = tx.objectStore('materials');
  const allMats = await reqPromise(matStore.getAll());

  for (const id of idSet) lecStore.delete(id);
  // Match Android Room ON DELETE SET NULL for lecture materials
  for (const mat of allMats) {
    if (mat.lectureId != null && idSet.has(mat.lectureId)) {
      matStore.put({ ...mat, lectureId: null });
    }
  }
  await txDone(tx);
}

// ---- Materials ----

export async function addMaterial(mat) {
  const db = await openDatabase();
  const tx = db.transaction('materials', 'readwrite');
  const id = await reqPromise(
    tx.objectStore('materials').add({
      subjectId: mat.subjectId,
      lectureId: mat.lectureId ?? null,
      title: mat.title.trim(),
      type: mat.type,
      content: mat.content || '',
      blob: mat.blob || null,
      fileName: mat.fileName || null,
      mimeType: mat.mimeType || null,
      isSyncedFromDrive: Boolean(mat.isSyncedFromDrive),
      createdAt: Date.now()
    })
  );
  await txDone(tx);
  return id;
}

export async function updateMaterial(mat) {
  const db = await openDatabase();
  const tx = db.transaction('materials', 'readwrite');
  tx.objectStore('materials').put(mat);
  await txDone(tx);
}

export async function updateMaterialsBatch(materials) {
  const db = await openDatabase();
  const tx = db.transaction('materials', 'readwrite');
  const store = tx.objectStore('materials');
  for (const m of materials) store.put(m);
  await txDone(tx);
}

export async function deleteMaterialsByIds(ids) {
  const db = await openDatabase();
  const tx = db.transaction('materials', 'readwrite');
  const store = tx.objectStore('materials');
  for (const id of ids) store.delete(id);
  await txDone(tx);
}

// ---- Backup Export & Restore ----

function blobToBase64(blob) {
  return new Promise((resolve) => {
    const reader = new FileReader();
    reader.onloadend = () => resolve(reader.result || null);
    reader.onerror = () => resolve(null);
    reader.readAsDataURL(blob);
  });
}

async function base64ToBlob(dataUrl) {
  if (!dataUrl || typeof dataUrl !== 'string' || !dataUrl.startsWith('data:')) return null;
  try {
    const res = await fetch(dataUrl);
    return await res.blob();
  } catch {
    return null;
  }
}

export async function exportFullBackupJson() {
  const { subjects, lectures, materials, settings } = await loadAllData();
  const serializedMaterials = await Promise.all(
    materials.map(async (m) => {
      const copy = { ...m };
      if (m.blob instanceof Blob) {
        copy.blobDataUrl = await blobToBase64(m.blob);
      }
      delete copy.blob;
      return copy;
    })
  );
  return JSON.stringify(
    {
      format: 'block-tracker-backup-v1',
      exportedAt: new Date().toISOString(),
      settings,
      subjects,
      lectures,
      materials: serializedMaterials
    },
    null,
    2
  );
}

export async function restoreFullBackupJson(jsonText) {
  const parsed = JSON.parse(jsonText);
  if (!parsed || !Array.isArray(parsed.subjects) || !Array.isArray(parsed.lectures)) {
    throw new Error('Invalid Block Tracker backup file.');
  }

  const hydratedMaterials = await Promise.all(
    (parsed.materials || []).map(async (m) => {
      const copy = { ...m };
      if (copy.blobDataUrl) {
        copy.blob = await base64ToBlob(copy.blobDataUrl);
        delete copy.blobDataUrl;
      }
      return copy;
    })
  );

  const db = await openDatabase();
  const tx = db.transaction(['subjects', 'lectures', 'materials', 'settings'], 'readwrite');
  tx.objectStore('subjects').clear();
  tx.objectStore('lectures').clear();
  tx.objectStore('materials').clear();

  for (const s of parsed.subjects) tx.objectStore('subjects').put(s);
  for (const l of parsed.lectures) tx.objectStore('lectures').put(l);
  for (const m of hydratedMaterials) tx.objectStore('materials').put(m);
  if (parsed.settings) {
    tx.objectStore('settings').put({ ...DEFAULT_SETTINGS, ...parsed.settings, id: 'app_settings' });
  }
  await txDone(tx);
}

export async function clearAllData() {
  const db = await openDatabase();
  const tx = db.transaction(['subjects', 'lectures', 'materials', 'settings'], 'readwrite');
  tx.objectStore('subjects').clear();
  tx.objectStore('lectures').clear();
  tx.objectStore('materials').clear();
  const store = tx.objectStore('settings');
  const current = (await reqPromise(store.get('app_settings'))) || { ...DEFAULT_SETTINGS };
  store.put({
    ...DEFAULT_SETTINGS,
    ...current,
    id: 'app_settings',
    driveLastSyncMillis: null,
    driveLastSyncError: null
  });
  await txDone(tx);
}

