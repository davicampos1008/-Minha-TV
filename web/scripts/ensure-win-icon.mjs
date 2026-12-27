import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const webRoot = path.resolve(__dirname, '..');
const targetIco = path.join(webRoot, 'electron', 'icon.ico');
const sourcePngCandidates = [
  path.join(webRoot, 'public', 'icon-192.png'),
  path.join(webRoot, 'public', 'app-icon.png'),
  path.join(webRoot, 'public', 'icon-512.png'),
];

function isValidIco(filePath) {
  try {
    const buf = fs.readFileSync(filePath);
    return buf.length >= 22 && buf.readUInt16LE(0) === 0 && buf.readUInt16LE(2) === 1 && buf.readUInt16LE(4) >= 1;
  } catch {
    return false;
  }
}

function buildPngWrappedIco(pngBuffer) {
  // Standard Windows Vista+ PNG-compressed ICO container (1 entry, 256x256 display size)
  const header = Buffer.alloc(6);
  header.writeUInt16LE(0, 0); // Reserved
  header.writeUInt16LE(1, 2); // Type: 1 = ICO
  header.writeUInt16LE(1, 4); // Image count: 1

  const entry = Buffer.alloc(16);
  entry.writeUInt8(0, 0); // 0 = 256px width
  entry.writeUInt8(0, 1); // 0 = 256px height
  entry.writeUInt8(0, 2); // Color palette
  entry.writeUInt8(0, 3); // Reserved
  entry.writeUInt16LE(1, 4); // Color planes
  entry.writeUInt16LE(32, 6); // Bits per pixel
  entry.writeUInt32LE(pngBuffer.length, 8); // Image byte size
  entry.writeUInt32LE(header.length + entry.length, 12); // Offset to PNG payload

  return Buffer.concat([header, entry, pngBuffer]);
}

fs.mkdirSync(path.dirname(targetIco), { recursive: true });

if (isValidIco(targetIco)) {
  console.log(`[ensure-win-icon] OK: ${path.relative(webRoot, targetIco)} já existe e é válido.`);
  process.exit(0);
}

const sourcePng = sourcePngCandidates.find((p) => fs.existsSync(p));
if (!sourcePng) {
  console.error('[ensure-win-icon] Nenhum PNG de origem encontrado em web/public/.');
  process.exit(1);
}

const pngBytes = fs.readFileSync(sourcePng);
const icoBytes = buildPngWrappedIco(pngBytes);
fs.writeFileSync(targetIco, icoBytes);
console.log(`[ensure-win-icon] Gerado ${path.relative(webRoot, targetIco)} a partir de ${path.basename(sourcePng)} (${icoBytes.length} bytes).`);
