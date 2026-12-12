import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.zip.*;

/** Java 17 source launcher. Checks the native libraries and the payload unpacked on the device. */
class CheckNativeAlignment {
    static int check(InputStream input, String prefix) throws IOException {
        int checked = 0;
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(input))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory() || (prefix.isEmpty() && !name.startsWith("lib/"))) continue;
                byte[] bytes = zip.readAllBytes();
                if (name.endsWith(".zip.so")) {
                    int nested = check(new ByteArrayInputStream(bytes), name + "/");
                    if (nested == 0) throw new IOException("No ELF in " + name);
                    checked += nested;
                    continue;
                }
                if (bytes.length < 64 || ByteBuffer.wrap(bytes).getInt() != 0x7f454c46) continue;
                if (bytes[4] != 2 || bytes[5] != 1) throw new IOException("Expected ELF64 LE in " + prefix + name);
                ByteBuffer elf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
                boolean loaded = false;
                for (int i = 0; i < Short.toUnsignedInt(elf.getShort(56)); i++) {
                    int header = Math.toIntExact(elf.getLong(32) + (long) Short.toUnsignedInt(elf.getShort(54)) * i);
                    if (elf.getInt(header) != 1) continue; // PT_LOAD
                    loaded = true;
                    long alignment = elf.getLong(header + 48);
                    long offset = elf.getLong(header + 8);
                    long address = elf.getLong(header + 16);
                    if (alignment < 16384 || (address - offset) % 16384 != 0)
                        throw new IOException("Incompatible PT_LOAD in " + prefix + name + " at " + header);
                }
                if (!loaded) throw new IOException("Missing PT_LOAD in " + prefix + name);
                checked++;
            }
        }
        return checked;
    }

    public static void main(String[] args) throws IOException {
        if (args.length == 0) throw new IllegalArgumentException("Expected one or more 64-bit APKs");
        for (String file : args) {
            int checked = check(Files.newInputStream(Path.of(file)), "");
            if (checked == 0) throw new IOException("No ELF in " + file);
            System.out.println(file + " - " + checked + " ELF64 OK (16 KiB)");
        }
    }
}
