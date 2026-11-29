// Lightweight zero-dependency ZIP reader for .xlsx, .ods, and Google Sheets HTML .zip exports
// Uses Central Directory (handles streaming data descriptors) + browser-native DecompressionStream('deflate-raw').

const MAX_ENTRY_BYTES = 25 * 1024 * 1024;
const MAX_ENTRIES = 500;

async function inflateRaw(compressedBytes) {
  if (typeof DecompressionStream === 'undefined') {
    throw new Error('This browser does not support native ZIP decompression.');
  }
  const ds = new DecompressionStream('deflate-raw');
  const writer = ds.writable.getWriter();
  const writePromise = writer.write(compressedBytes).then(() => writer.close());

  const reader = ds.readable.getReader();
  const chunks = [];
  let total = 0;
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.byteLength;
    if (total > MAX_ENTRY_BYTES) {
      throw new Error('ZIP entry exceeds maximum allowed size.');
    }
    chunks.push(value);
  }
  await writePromise;

  const out = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    out.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return out;
}

export function isZipBytes(bytes) {
  return bytes && bytes.length >= 4 &&
    bytes[0] === 0x50 && bytes[1] === 0x4B &&
    (bytes[2] === 0x03 || bytes[2] === 0x05);
}

/**
 * Extracts matching entries from a ZIP ArrayBuffer / Uint8Array.
 * @param {Uint8Array} bytes
 * @param {(normalizedLowerName: string) => boolean} filterFn
 * @returns {Promise<Map<string, Uint8Array>>}
 */
export async function readZipEntries(bytes, filterFn = () => true) {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const decoder = new TextDecoder('utf-8');

  // Locate End of Central Directory (EOCD: 0x06054b50) scanning backwards (up to 65KB comment)
  const minPos = Math.max(0, bytes.length - 65557);
  let eocdPos = -1;
  for (let p = bytes.length - 22; p >= minPos; p--) {
    if (view.getUint32(p, true) === 0x06054b50) {
      eocdPos = p;
      break;
    }
  }
  if (eocdPos < 0) {
    throw new Error('Invalid or corrupted ZIP/XLSX archive.');
  }

  const totalEntries = Math.min(view.getUint16(eocdPos + 10, true), MAX_ENTRIES);
  const cdSize = view.getUint32(eocdPos + 12, true);
  const cdOffset = view.getUint32(eocdPos + 16, true);
  if (cdOffset + cdSize > bytes.length) {
    throw new Error('Corrupted ZIP central directory.');
  }

  const result = new Map();
  let pos = cdOffset;

  for (let i = 0; i < totalEntries; i++) {
    if (pos + 46 > bytes.length || view.getUint32(pos, true) !== 0x02014b50) break;

    const method = view.getUint16(pos + 10, true);
    const compSize = view.getUint32(pos + 20, true);
    const uncompSize = view.getUint32(pos + 24, true);
    const nameLen = view.getUint16(pos + 28, true);
    const extraLen = view.getUint16(pos + 30, true);
    const commentLen = view.getUint16(pos + 32, true);
    const localHeaderOffset = view.getUint32(pos + 42, true);

    const rawName = decoder.decode(bytes.subarray(pos + 46, pos + 46 + nameLen));
    const normName = rawName.replace(/\\/g, '/').replace(/^\/+/, '').toLowerCase();

    pos += 46 + nameLen + extraLen + commentLen;

    if (normName.endsWith('/') || !filterFn(normName)) continue;
    if (uncompSize > MAX_ENTRY_BYTES) continue;

    if (localHeaderOffset + 30 > bytes.length || view.getUint32(localHeaderOffset, true) !== 0x04034b50) {
      continue;
    }
    const localNameLen = view.getUint16(localHeaderOffset + 26, true);
    const localExtraLen = view.getUint16(localHeaderOffset + 28, true);
    const dataStart = localHeaderOffset + 30 + localNameLen + localExtraLen;
    if (dataStart + compSize > bytes.length) continue;

    const slice = bytes.subarray(dataStart, dataStart + compSize);
    if (method === 0) {
      result.set(normName, new Uint8Array(slice));
    } else if (method === 8) {
      const inflated = await inflateRaw(slice);
      result.set(normName, inflated);
    }
  }

  return result;
}
