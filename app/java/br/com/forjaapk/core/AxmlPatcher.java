package br.com.forjaapk.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Editor mínimo de AndroidManifest.xml binário (AXML).
 *
 * Troca textos do string pool mantendo os índices (pacote, rótulo, versão)
 * e ajusta atributos inteiros (versionCode, screenOrientation). O restante
 * dos chunks é copiado byte a byte, então o manifesto continua válido para
 * o Android sem precisar do aapt2 no aparelho.
 */
public final class AxmlPatcher {

    private static final int CHUNK_STRING_POOL = 0x0001;
    private static final int CHUNK_START_ELEMENT = 0x0102;
    private static final int CHUNK_END_ELEMENT = 0x0103;
    private static final int TYPE_BOOLEAN = 0x12;
    private static final int UTF8_FLAG = 1 << 8;
    private static final int TYPE_INT_DEC = 0x10;

    private AxmlPatcher() {}

    /**
     * @param axml          manifesto binário original
     * @param replacements  texto exato -> texto novo (aplicado a toda ocorrência)
     * @param intAttrs      "elemento.atributo" -> novo valor inteiro
     */
    public static byte[] patch(byte[] axml, Map<String, String> replacements,
                               Map<String, Integer> intAttrs) throws IOException {
        return patch(axml, replacements, intAttrs, null, null);
    }

    /**
     * @param boolAttrs       "elemento.atributo" -> valor booleano
     * @param keepPermissions permissões android.permission.* que ficam no
     *                        manifesto (null = manter todas as do template)
     */
    public static byte[] patch(byte[] axml, Map<String, String> replacements,
                               Map<String, Integer> intAttrs,
                               Map<String, Boolean> boolAttrs,
                               java.util.Set<String> keepPermissions) throws IOException {
        if (axml.length < 8 || u16(axml, 0) != 0x0003) {
            throw new IOException("Manifesto binário inválido");
        }
        List<String> strings = null;
        ByteArrayOutputStream out = new ByteArrayOutputStream(axml.length + 256);
        out.write(axml, 0, 8); // cabeçalho do arquivo (tamanho corrigido no fim)

        int pos = 8;
        boolean skippingPermissionEnd = false;
        while (pos + 8 <= axml.length) {
            int type = u16(axml, pos);
            int headerSize = u16(axml, pos + 2);
            int size = (int) u32(axml, pos + 4);
            if (size < 8 || pos + size > axml.length) {
                throw new IOException("Chunk de manifesto inválido em " + pos);
            }
            if (skippingPermissionEnd && type == CHUNK_END_ELEMENT) {
                skippingPermissionEnd = false;
                pos += size;
                continue;
            }
            if (type == CHUNK_START_ELEMENT && strings != null && keepPermissions != null
                    && "uses-permission".equals(elementName(axml, pos, strings))) {
                String permission = attributeStringValue(axml, pos, strings, "name");
                if (permission != null && !keepPermissions.contains(permission)) {
                    skippingPermissionEnd = true;
                    pos += size;
                    continue;
                }
            }
            if (type == CHUNK_STRING_POOL) {
                strings = readStringPool(axml, pos, headerSize, size);
                for (int i = 0; i < strings.size(); i++) {
                    String novo = replacements.get(strings.get(i));
                    if (novo != null) strings.set(i, novo);
                }
                out.write(buildStringPool(strings));
            } else if (type == CHUNK_START_ELEMENT && strings != null
                    && (!intAttrs.isEmpty() || (boolAttrs != null && !boolAttrs.isEmpty()))) {
                byte[] chunk = new byte[size];
                System.arraycopy(axml, pos, chunk, 0, size);
                patchIntAttrs(chunk, strings, intAttrs, boolAttrs);
                out.write(chunk);
            } else {
                out.write(axml, pos, size);
            }
            pos += size;
        }
        byte[] result = out.toByteArray();
        put32(result, 4, result.length);
        return result;
    }

    private static String elementName(byte[] data, int chunkPos, List<String> strings) {
        int nameIdx = (int) u32(data, chunkPos + 20);
        return nameIdx >= 0 && nameIdx < strings.size() ? strings.get(nameIdx) : "";
    }

    private static String attributeStringValue(byte[] data, int chunkPos,
                                               List<String> strings, String attrName) {
        int attrStart = u16(data, chunkPos + 24);
        int attrSize = u16(data, chunkPos + 26);
        int attrCount = u16(data, chunkPos + 28);
        int base = chunkPos + 16 + attrStart;
        for (int i = 0; i < attrCount; i++) {
            int off = base + i * attrSize;
            if (off + 20 > data.length) return null;
            int nameIdx = (int) u32(data, off + 4);
            if (nameIdx < 0 || nameIdx >= strings.size()) continue;
            if (!attrName.equals(strings.get(nameIdx))) continue;
            int rawIdx = (int) u32(data, off + 8);
            if (rawIdx >= 0 && rawIdx < strings.size()) return strings.get(rawIdx);
            int dataIdx = (int) u32(data, off + 16);
            return dataIdx >= 0 && dataIdx < strings.size() ? strings.get(dataIdx) : null;
        }
        return null;
    }

    private static void patchIntAttrs(byte[] chunk, List<String> strings,
                                      Map<String, Integer> intAttrs,
                                      Map<String, Boolean> boolAttrs) {
        // ResXMLTree_node (16) + attrExt: ns, name, attributeStart, attributeSize,
        // attributeCount, idIndex, classIndex, styleIndex
        int nameIdx = (int) u32(chunk, 20);
        String element = nameIdx >= 0 && nameIdx < strings.size() ? strings.get(nameIdx) : "";
        int attrStart = u16(chunk, 24);
        int attrSize = u16(chunk, 26);
        int attrCount = u16(chunk, 28);
        int base = 16 + attrStart;
        for (int i = 0; i < attrCount; i++) {
            int off = base + i * attrSize;
            if (off + 20 > chunk.length) return;
            int attrNameIdx = (int) u32(chunk, off + 4);
            if (attrNameIdx < 0 || attrNameIdx >= strings.size()) continue;
            String key = element + "." + strings.get(attrNameIdx);
            Integer value = intAttrs.get(key);
            Boolean boolValue = boolAttrs == null ? null : boolAttrs.get(key);
            if (value == null && boolValue == null) continue;
            put32(chunk, off + 8, 0xFFFFFFFFL); // rawValue = nenhum
            put16(chunk, off + 12, 8);          // typedValue.size
            chunk[off + 14] = 0;               // res0
            if (boolValue != null) {
                chunk[off + 15] = (byte) TYPE_BOOLEAN;
                put32(chunk, off + 16, boolValue ? 0xFFFFFFFFL : 0L);
            } else {
                chunk[off + 15] = (byte) TYPE_INT_DEC;
                put32(chunk, off + 16, value & 0xFFFFFFFFL);
            }
        }
    }

    private static List<String> readStringPool(byte[] data, int pos, int headerSize, int size)
            throws IOException {
        int count = (int) u32(data, pos + 8);
        int styleCount = (int) u32(data, pos + 12);
        int flags = (int) u32(data, pos + 16);
        int stringsStart = (int) u32(data, pos + 20);
        if (styleCount > 0) throw new IOException("String pool com estilos não suportado");
        boolean utf8 = (flags & UTF8_FLAG) != 0;
        List<String> result = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int off = pos + stringsStart + (int) u32(data, pos + headerSize + i * 4);
            result.add(utf8 ? readUtf8(data, off) : readUtf16(data, off));
        }
        return result;
    }

    private static String readUtf8(byte[] data, int off) {
        int[] p = {off};
        readLen8(data, p); // comprimento em UTF-16 (ignorado)
        int byteLen = readLen8(data, p);
        return new String(data, p[0], byteLen, StandardCharsets.UTF_8);
    }

    private static int readLen8(byte[] data, int[] p) {
        int b = data[p[0]++] & 0xFF;
        if ((b & 0x80) != 0) b = ((b & 0x7F) << 8) | (data[p[0]++] & 0xFF);
        return b;
    }

    private static String readUtf16(byte[] data, int off) {
        int len = u16(data, off);
        off += 2;
        if ((len & 0x8000) != 0) {
            len = ((len & 0x7FFF) << 16) | u16(data, off);
            off += 2;
        }
        return new String(data, off, len * 2, StandardCharsets.UTF_16LE);
    }

    private static byte[] buildStringPool(List<String> strings) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        int[] offsets = new int[strings.size()];
        for (int i = 0; i < strings.size(); i++) {
            offsets[i] = body.size();
            String s = strings.get(i);
            byte[] utf8 = s.getBytes(StandardCharsets.UTF_8);
            writeLen8(body, s.length());
            writeLen8(body, utf8.length);
            body.write(utf8);
            body.write(0);
        }
        while (body.size() % 4 != 0) body.write(0);

        int headerSize = 28;
        int stringsStart = headerSize + strings.size() * 4;
        int total = stringsStart + body.size();
        ByteArrayOutputStream out = new ByteArrayOutputStream(total);
        write16(out, CHUNK_STRING_POOL);
        write16(out, headerSize);
        write32(out, total);
        write32(out, strings.size());
        write32(out, 0); // styleCount
        write32(out, UTF8_FLAG);
        write32(out, stringsStart);
        write32(out, 0); // stylesStart
        for (int off : offsets) write32(out, off);
        out.write(body.toByteArray());
        return out.toByteArray();
    }

    private static void writeLen8(ByteArrayOutputStream out, int len) {
        if (len > 0x7FFF) throw new IllegalArgumentException("Texto longo demais: " + len);
        if (len >= 0x80) out.write(0x80 | (len >> 8));
        out.write(len & 0xFF);
    }

    static int u16(byte[] d, int off) {
        return (d[off] & 0xFF) | ((d[off + 1] & 0xFF) << 8);
    }

    static long u32(byte[] d, int off) {
        return (d[off] & 0xFFL) | ((d[off + 1] & 0xFFL) << 8)
                | ((d[off + 2] & 0xFFL) << 16) | ((d[off + 3] & 0xFFL) << 24);
    }

    static void put16(byte[] d, int off, int v) {
        d[off] = (byte) v;
        d[off + 1] = (byte) (v >> 8);
    }

    static void put32(byte[] d, int off, long v) {
        d[off] = (byte) v;
        d[off + 1] = (byte) (v >> 8);
        d[off + 2] = (byte) (v >> 16);
        d[off + 3] = (byte) (v >> 24);
    }

    private static void write16(ByteArrayOutputStream out, int v) {
        out.write(v & 0xFF);
        out.write((v >> 8) & 0xFF);
    }

    private static void write32(ByteArrayOutputStream out, long v) {
        out.write((int) (v & 0xFF));
        out.write((int) ((v >> 8) & 0xFF));
        out.write((int) ((v >> 16) & 0xFF));
        out.write((int) ((v >> 24) & 0xFF));
    }
}
