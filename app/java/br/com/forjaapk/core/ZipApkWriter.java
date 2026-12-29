package br.com.forjaapk.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.Deflater;

/**
 * Escritor ZIP mínimo para APK: entradas STORED alinhadas em 4 bytes
 * (resources.arsc e mídia) e DEFLATED com tamanhos no cabeçalho local
 * (sem data descriptor, para o instalador do Android nunca tropeçar).
 */
public final class ZipApkWriter {

    public static final int STORED = 0;
    public static final int DEFLATED = 8;

    public abstract static class Entry {
        public final String name;
        public final int method;

        protected Entry(String name, int method) {
            this.name = name;
            this.method = method;
        }

        abstract long size() throws IOException;
        abstract long crc() throws IOException;
        abstract InputStream open() throws IOException;
    }

    public static final class BytesEntry extends Entry {
        private final byte[] data;

        public BytesEntry(String name, byte[] data, int method) {
            super(name, method);
            this.data = data;
        }

        @Override long size() { return data.length; }

        @Override long crc() {
            CRC32 crc = new CRC32();
            crc.update(data);
            return crc.getValue();
        }

        @Override InputStream open() { return new ByteArrayInputStream(data); }
    }

    public static final class FileEntry extends Entry {
        private final File file;
        private long size = -1;
        private long crc = -1;

        public FileEntry(String name, File file, int method) {
            super(name, method);
            this.file = file;
        }

        private void measure() throws IOException {
            if (size >= 0) return;
            CRC32 c = new CRC32();
            long total = 0;
            try (InputStream in = new FileInputStream(file)) {
                byte[] buf = new byte[64 * 1024];
                int r;
                while ((r = in.read(buf)) > 0) {
                    c.update(buf, 0, r);
                    total += r;
                }
            }
            size = total;
            crc = c.getValue();
        }

        @Override long size() { return file.length(); }
        @Override long crc() throws IOException { measure(); return crc; }
        @Override InputStream open() throws IOException { return new FileInputStream(file); }
    }

    public static final class Result {
        public long entriesLength;      // onde começa o bloco de assinatura
        public byte[] centralDirectory;
        public byte[] eocd;             // com offset do CD = entriesLength
    }

    private static final class Written {
        Entry entry;
        long crc, size, compressedSize, localOffset;
    }

    private final OutputStream out;
    private long offset;
    private final int dosTime;
    private final int dosDate;

    public ZipApkWriter(OutputStream out) {
        this.out = out;
        Calendar now = Calendar.getInstance();
        dosTime = (now.get(Calendar.HOUR_OF_DAY) << 11)
                | (now.get(Calendar.MINUTE) << 5)
                | (now.get(Calendar.SECOND) / 2);
        dosDate = ((Math.max(1980, now.get(Calendar.YEAR)) - 1980) << 9)
                | ((now.get(Calendar.MONTH) + 1) << 5)
                | now.get(Calendar.DAY_OF_MONTH);
    }

    public Result writeAll(List<Entry> entries) throws IOException {
        if (entries.size() >= 0xFFFF) throw new IOException("Arquivos demais para um APK");
        List<Written> written = new ArrayList<>(entries.size());
        for (Entry e : entries) written.add(writeEntry(e));

        Result result = new Result();
        result.entriesLength = offset;
        ByteArrayOutputStream cd = new ByteArrayOutputStream();
        for (Written w : written) writeCentral(cd, w);
        result.centralDirectory = cd.toByteArray();

        ByteArrayOutputStream eocd = new ByteArrayOutputStream(22);
        write32(eocd, 0x06054b50L);
        write16(eocd, 0); // disco
        write16(eocd, 0); // disco do CD
        write16(eocd, written.size());
        write16(eocd, written.size());
        write32(eocd, result.centralDirectory.length);
        write32(eocd, result.entriesLength); // corrigido depois da assinatura
        write16(eocd, 0); // comentário
        result.eocd = eocd.toByteArray();
        return result;
    }

    private Written writeEntry(Entry e) throws IOException {
        byte[] name = e.name.getBytes(StandardCharsets.UTF_8);
        Written w = new Written();
        w.entry = e;
        w.size = e.size();
        w.localOffset = offset;
        if (w.size > 0xFFFFFFFFL || offset > 0xFFFFFFFFL) {
            throw new IOException("APK grande demais (limite de 4 GB)");
        }

        // Comprime antes para gravar tamanhos reais no cabeçalho local.
        byte[] compressedBytes = null;
        File compressedFile = null;
        if (e.method == DEFLATED) {
            // uma passada só: comprime e calcula o CRC ao mesmo tempo
            // (antes cada arquivo era lido duas vezes no aparelho)
            try (CheckedInputStream in = new CheckedInputStream(e.open(), new CRC32())) {
                if (w.size <= 8 * 1024 * 1024) {
                    ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                    deflateTo(in, buffer);
                    compressedBytes = buffer.toByteArray();
                    w.compressedSize = compressedBytes.length;
                } else {
                    compressedFile = File.createTempFile("forja-entry", ".deflate");
                    try (OutputStream fileOut = new java.io.FileOutputStream(compressedFile)) {
                        deflateTo(in, fileOut);
                    }
                    w.compressedSize = compressedFile.length();
                }
                w.crc = in.getChecksum().getValue();
            }
        } else {
            w.crc = e.crc();
            w.compressedSize = w.size;
        }

        int extraLen = 0;
        if (e.method == STORED) {
            long dataStart = offset + 30 + name.length;
            int pad = (int) ((4 - (dataStart % 4)) % 4);
            extraLen = pad == 0 ? 0 : pad + 4;
            if (extraLen > 0 && (dataStart + extraLen) % 4 != 0) extraLen += 4;
        }

        ByteArrayOutputStream header = new ByteArrayOutputStream();
        write32(header, 0x04034b50L);
        write16(header, e.method == DEFLATED ? 20 : 10);
        write16(header, 0x800);
        write16(header, e.method);
        write16(header, dosTime);
        write16(header, dosDate);
        write32(header, w.crc);
        write32(header, w.compressedSize);
        write32(header, w.size);
        write16(header, name.length);
        write16(header, extraLen);
        header.write(name);
        if (extraLen > 0) {
            write16(header, 0xd935);
            write16(header, extraLen - 4);
            for (int i = 0; i < extraLen - 4; i++) header.write(0);
        }
        emit(header.toByteArray());

        try {
            if (compressedBytes != null) {
                emit(compressedBytes);
            } else if (compressedFile != null) {
                try (InputStream in = new FileInputStream(compressedFile)) {
                    copy(in);
                }
            } else {
                try (InputStream in = e.open()) {
                    copy(in);
                }
            }
        } finally {
            if (compressedFile != null) compressedFile.delete();
        }
        return w;
    }

    private void writeCentral(ByteArrayOutputStream cd, Written w) throws IOException {
        byte[] name = w.entry.name.getBytes(StandardCharsets.UTF_8);
        write32(cd, 0x02014b50L);
        write16(cd, 20); // versão que criou
        write16(cd, w.entry.method == DEFLATED ? 20 : 10);
        write16(cd, 0x800);
        write16(cd, w.entry.method);
        write16(cd, dosTime);
        write16(cd, dosDate);
        write32(cd, w.crc);
        write32(cd, w.compressedSize);
        write32(cd, w.size);
        write16(cd, name.length);
        write16(cd, 0); // extra
        write16(cd, 0); // comentário
        write16(cd, 0); // disco inicial
        write16(cd, 0); // atributos internos
        write32(cd, 0); // atributos externos
        write32(cd, w.localOffset);
        cd.write(name);
    }

    private long copy(InputStream in) throws IOException {
        byte[] buf = new byte[64 * 1024];
        long total = 0;
        int r;
        while ((r = in.read(buf)) > 0) {
            out.write(buf, 0, r);
            offset += r;
            total += r;
        }
        return total;
    }

    private void deflateTo(InputStream in, OutputStream target) throws IOException {
        Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
        byte[] inBuf = new byte[64 * 1024];
        byte[] outBuf = new byte[64 * 1024];
        try {
            int r;
            while ((r = in.read(inBuf)) > 0) {
                deflater.setInput(inBuf, 0, r);
                while (!deflater.needsInput()) {
                    int n = deflater.deflate(outBuf);
                    if (n > 0) target.write(outBuf, 0, n);
                }
            }
            deflater.finish();
            while (!deflater.finished()) {
                int n = deflater.deflate(outBuf);
                if (n > 0) target.write(outBuf, 0, n);
            }
        } finally {
            deflater.end();
        }
    }

    private void emit(byte[] data) throws IOException {
        out.write(data);
        offset += data.length;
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
