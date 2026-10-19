package dev.itemloom.paper.binding;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** Durable ownership-return intents; item bytes remain available for uncertain recovery. */
public final class ReturnJournal {
    private static final int MAGIC = 0x4D4B4252;
    private static final int MAX_PAYLOAD = 8 * 1024 * 1024;
    private static final int MAX_FILE = 3 * MAX_PAYLOAD + 65_536;

    public enum State {
        PREPARED,
        TAGGED,
        REMOVED,
        MAIL_PENDING,
        DELIVERY_STARTED,
        COMPLETED,
        CANCELLED
    }

    public record Entry(
            UUID id,
            UUID holder,
            int slot,
            UUID owner,
            String ownerName,
            BindingSettings.ForeignAction action,
            String sender,
            String reason,
            State state,
            byte[] original,
            byte[] remaining,
            byte[] returned) {
        public Entry {
            if (slot < -1 || slot > 40) {
                throw new IllegalArgumentException("Invalid source slot");
            }
            original = copy(original, false);
            remaining = copy(remaining, true);
            returned = copy(returned, false);
        }

        @Override
        public byte[] original() {
            return original.clone();
        }

        @Override
        public byte[] remaining() {
            return remaining == null ? null : remaining.clone();
        }

        @Override
        public byte[] returned() {
            return returned.clone();
        }

        public Entry withState(State value) {
            return new Entry(
                    id, holder, slot, owner, ownerName, action, sender, reason, value, original,
                    remaining, returned);
        }

        private static byte[] copy(byte[] bytes, boolean nullable) {
            if (nullable && bytes == null) {
                return null;
            }
            if (bytes == null || bytes.length < 1 || bytes.length > MAX_PAYLOAD) {
                throw new IllegalArgumentException("Invalid return item payload");
            }
            return bytes.clone();
        }
    }

    private final Path directory;

    public ReturnJournal(Path directory) throws IOException {
        this.directory = directory.toAbsolutePath().normalize();
        Files.createDirectories(this.directory);
    }

    public void save(Entry entry) throws IOException {
        byte[] bytes = encode(entry);
        Path destination = path(entry.id());
        Path temporary = directory.resolve(entry.id() + ".writing");
        try (FileChannel channel =
                FileChannel.open(
                        temporary,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING,
                        StandardOpenOption.WRITE)) {
            ByteBuffer buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
            channel.force(true);
        }
        // An unsupported atomic rename must fail before any inventory side effect.
        Files.move(
                temporary,
                destination,
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
    }

    public Entry read(UUID id) throws IOException {
        Path file = path(id);
        if (!Files.exists(file)) {
            return null;
        }
        if (Files.size(file) > MAX_FILE) {
            throw new IOException("Oversized binding return journal " + file);
        }
        Entry entry = decode(Files.readAllBytes(file));
        if (!entry.id().equals(id)) {
            throw new IOException("Binding return journal ID mismatch " + file);
        }
        return entry;
    }

    public List<Entry> entries() throws IOException {
        List<Entry> entries = new ArrayList<>();
        try (var files = Files.newDirectoryStream(directory, "*.return")) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                UUID id;
                try {
                    id = UUID.fromString(name.substring(0, name.length() - ".return".length()));
                } catch (IllegalArgumentException failure) {
                    throw new IOException(
                            "Invalid binding return journal filename " + name, failure);
                }
                entries.add(read(id));
            }
        }
        return List.copyOf(entries);
    }

    private Path path(UUID id) {
        return directory.resolve(id + ".return");
    }

    static byte[] encode(Entry entry) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(body)) {
            output.writeInt(MAGIC);
            output.writeInt(1);
            output.writeUTF(entry.id().toString());
            output.writeUTF(entry.holder().toString());
            output.writeInt(entry.slot());
            output.writeUTF(entry.owner().toString());
            output.writeUTF(entry.ownerName());
            output.writeUTF(entry.action().name());
            output.writeUTF(entry.sender());
            output.writeUTF(entry.reason());
            output.writeUTF(entry.state().name());
            writeBytes(output, entry.original());
            writeBytes(output, entry.remaining());
            writeBytes(output, entry.returned());
        }
        byte[] content = body.toByteArray();
        body.writeBytes(digest(content));
        return body.toByteArray();
    }

    static Entry decode(byte[] bytes) throws IOException {
        if (bytes.length < 40 || bytes.length > MAX_FILE) {
            throw new IOException("Invalid binding return journal length");
        }
        byte[] content = Arrays.copyOf(bytes, bytes.length - 32);
        if (!MessageDigest.isEqual(
                digest(content), Arrays.copyOfRange(bytes, bytes.length - 32, bytes.length))) {
            throw new IOException("Binding return journal checksum mismatch");
        }
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(content))) {
            if (input.readInt() != MAGIC || input.readInt() != 1) {
                throw new IOException("Unsupported binding return journal");
            }
            Entry entry =
                    new Entry(
                            UUID.fromString(input.readUTF()),
                            UUID.fromString(input.readUTF()),
                            input.readInt(),
                            UUID.fromString(input.readUTF()),
                            input.readUTF(),
                            BindingSettings.ForeignAction.valueOf(input.readUTF()),
                            input.readUTF(),
                            input.readUTF(),
                            State.valueOf(input.readUTF()),
                            readBytes(input, false),
                            readBytes(input, true),
                            readBytes(input, false));
            if (input.available() != 0) {
                throw new IOException("Trailing binding return journal data");
            }
            return entry;
        } catch (IllegalArgumentException failure) {
            throw new IOException("Invalid binding return journal value", failure);
        }
    }

    private static void writeBytes(DataOutputStream output, byte[] value) throws IOException {
        output.writeInt(value == null ? -1 : value.length);
        if (value != null) {
            output.write(value);
        }
    }

    private static byte[] readBytes(DataInputStream input, boolean nullable) throws IOException {
        int length = input.readInt();
        if (length == -1 && nullable) {
            return null;
        }
        if (length < 1 || length > MAX_PAYLOAD) {
            throw new IOException("Invalid binding return item length");
        }
        byte[] bytes = input.readNBytes(length);
        if (bytes.length != length) {
            throw new IOException("Truncated binding return item");
        }
        return bytes;
    }

    private static byte[] digest(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
