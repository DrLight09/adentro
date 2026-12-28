/* Algunos videos declaran un nivel H.264 que no existe (p. ej. 0,3): WebCodecs los rechaza
   aunque el teléfono los decodifica. Se corrige solo lo declarado, no el archivo. */
export function fixLevel(config) {
  const m = /^(avc[13]\.[0-9a-f]{4})([0-9a-f]{2})$/i.exec(config?.codec || '');
  if (!m || parseInt(m[2], 16) >= 9) return config;
  const blocks = Math.ceil((config.codedWidth || 1920) / 16) * Math.ceil((config.codedHeight || 1080) / 16);
  const level = blocks <= 8192 ? 0x28 : 0x33;
  const out = { ...config, codec: m[1] + level.toString(16) };
  if (config.description) {
    const d = config.description, bytes = new Uint8Array(ArrayBuffer.isView(d) ? d.buffer.slice(d.byteOffset, d.byteOffset + d.byteLength) : d.slice(0));
    bytes[3] = level;
    if ((bytes[5] & 31) && (bytes[8] & 31) === 7) bytes[11] = level;
    out.description = bytes;
  }
  return out;
}
export function repairTrack(video) {
  const backing = video?._backing;
  if (!backing) return;
  const read = backing.getDecoderConfig.bind(backing);
  backing.getDecoderConfig = async () => fixLevel(await read());
}
