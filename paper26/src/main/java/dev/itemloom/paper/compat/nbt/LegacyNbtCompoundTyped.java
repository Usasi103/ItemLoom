package dev.itemloom.paper.compat.nbt;

import dev.itemloom.paper.compat.script.EscapedPath;
import java.util.*;
import net.minecraft.nbt.*;
import org.bukkit.inventory.ItemStack;

/** Deep-path typed getters and setters for {@link LegacyNbt.Compound}. */
abstract class LegacyNbtCompoundTyped extends LegacyNbtCompoundBase {
    LegacyNbtCompoundTyped() {
        super();
    }

    LegacyNbtCompoundTyped(CompoundTag tag) {
        super(tag);
    }

    public byte getDeepByte(String key) {
        return getDeepByte(key, (byte) 0);
    }

    public byte getDeepByte(String key, byte fallback) {
        LegacyNbt value = getDeep(key);
        return value instanceof Numeric n ? n.getAsByte() : fallback;
    }

    public Byte getDeepByteOrNull(String key) {
        LegacyNbt value = getDeep(key);
        return value instanceof Numeric n ? n.getAsByte() : null;
    }

    public short getDeepShort(String key) {
        return getDeepShort(key, (short) 0);
    }

    public short getDeepShort(String key, short fallback) {
        LegacyNbt value = getDeep(key);
        return value instanceof Numeric n ? n.getAsShort() : fallback;
    }

    public Short getDeepShortOrNull(String key) {
        LegacyNbt value = getDeep(key);
        return value instanceof Numeric n ? n.getAsShort() : null;
    }

    public int getDeepInt(String key) {
        return getDeepInt(key, (int) 0);
    }

    public int getDeepInt(String key, int fallback) {
        LegacyNbt value = getDeep(key);
        return value instanceof Numeric n ? n.getAsInt() : fallback;
    }

    public Integer getDeepIntOrNull(String key) {
        LegacyNbt value = getDeep(key);
        return value instanceof Numeric n ? n.getAsInt() : null;
    }

    public long getDeepLong(String key) {
        return getDeepLong(key, (long) 0);
    }

    public long getDeepLong(String key, long fallback) {
        LegacyNbt value = getDeep(key);
        return value instanceof Numeric n ? n.getAsLong() : fallback;
    }

    public Long getDeepLongOrNull(String key) {
        LegacyNbt value = getDeep(key);
        return value instanceof Numeric n ? n.getAsLong() : null;
    }

    public float getDeepFloat(String key) {
        return getDeepFloat(key, (float) 0);
    }

    public float getDeepFloat(String key, float fallback) {
        LegacyNbt value = getDeep(key);
        return value instanceof Numeric n ? n.getAsFloat() : fallback;
    }

    public Float getDeepFloatOrNull(String key) {
        LegacyNbt value = getDeep(key);
        return value instanceof Numeric n ? n.getAsFloat() : null;
    }

    public double getDeepDouble(String key) {
        return getDeepDouble(key, (double) 0);
    }

    public double getDeepDouble(String key, double fallback) {
        LegacyNbt value = getDeep(key);
        return value instanceof Numeric n ? n.getAsDouble() : fallback;
    }

    public Double getDeepDoubleOrNull(String key) {
        LegacyNbt value = getDeep(key);
        return value instanceof Numeric n ? n.getAsDouble() : null;
    }

    public byte[] getDeepByteArray(String key) {
        return getDeepByteArray(key, new byte[0]);
    }

    public byte[] getDeepByteArray(String key, byte[] fallback) {
        LegacyNbt value = getDeep(key);
        return value instanceof ByteArray array ? array.getAsByteArray() : fallback;
    }

    public byte[] getDeepByteArrayOrNull(String key) {
        return getDeepByteArray(key, null);
    }

    public int[] getDeepIntArray(String key) {
        return getDeepIntArray(key, new int[0]);
    }

    public int[] getDeepIntArray(String key, int[] fallback) {
        LegacyNbt value = getDeep(key);
        return value instanceof IntArray array ? array.getAsIntArray() : fallback;
    }

    public int[] getDeepIntArrayOrNull(String key) {
        return getDeepIntArray(key, null);
    }

    public long[] getDeepLongArray(String key) {
        return getDeepLongArray(key, new long[0]);
    }

    public long[] getDeepLongArray(String key, long[] fallback) {
        LegacyNbt value = getDeep(key);
        return value instanceof LongArray array ? array.getAsLongArray() : fallback;
    }

    public long[] getDeepLongArrayOrNull(String key) {
        return getDeepLongArray(key, null);
    }

    public Compound getDeepCompound(String key) {
        return getDeepCompound(key, null);
    }

    public Compound getDeepCompoundOrNull(String key) {
        return getDeepCompound(key, null);
    }

    public Compound getDeepCompound(String key, Compound fallback) {
        LegacyNbt value = getDeep(key);
        return value instanceof Compound typed ? typed : fallback;
    }

    public ListValue getDeepList(String key) {
        return getDeepList(key, null);
    }

    public ListValue getDeepListOrNull(String key) {
        return getDeepList(key, null);
    }

    public ListValue getDeepList(String key, ListValue fallback) {
        LegacyNbt value = getDeep(key);
        return value instanceof ListValue typed ? typed : fallback;
    }

    public String getDeepString(String key) {
        return getDeepString(key, null);
    }

    public String getDeepStringOrNull(String key) {
        return getDeepString(key, null);
    }

    public String getDeepString(String key, String fallback) {
        LegacyNbt value = getDeep(key);
        return value == null ? fallback : value.getAsString();
    }

    public boolean getDeepBoolean(String key) {
        return getDeepBoolean(key, false);
    }

    public Boolean getDeepBooleanOrNull(String key) {
        LegacyNbt value = getDeep(key);
        return value instanceof Numeric n ? n.getAsByte() != 0 : null;
    }

    public boolean getDeepBoolean(String key, boolean fallback) {
        LegacyNbt value = getDeep(key);
        return value instanceof Numeric n ? n.getAsByte() != 0 : fallback;
    }

    public Compound getOrCreateCompound(String key) {
        Compound value = getCompound(key);
        if (value != null) return value;
        value = new Compound();
        put(key, value);
        return value;
    }

    public ListValue getOrCreateList(String key) {
        ListValue value = getList(key);
        if (value != null) return value;
        value = new ListValue();
        put(key, value);
        return value;
    }

    public void putByte(String key, byte value) {
        put(key, ByteValue.valueOf(value));
    }

    public void putDeepByte(String key, byte value) {
        putDeep(key, ByteValue.valueOf(value));
    }

    public void putDeepByte(String key, byte value, boolean force) {
        putDeep(key, ByteValue.valueOf(value), force);
    }

    public void putShort(String key, short value) {
        put(key, ShortValue.valueOf(value));
    }

    public void putDeepShort(String key, short value) {
        putDeep(key, ShortValue.valueOf(value));
    }

    public void putDeepShort(String key, short value, boolean force) {
        putDeep(key, ShortValue.valueOf(value), force);
    }

    public void putInt(String key, int value) {
        put(key, IntValue.valueOf(value));
    }

    public void putDeepInt(String key, int value) {
        putDeep(key, IntValue.valueOf(value));
    }

    public void putDeepInt(String key, int value, boolean force) {
        putDeep(key, IntValue.valueOf(value), force);
    }

    public void putLong(String key, long value) {
        put(key, LongValue.valueOf(value));
    }

    public void putDeepLong(String key, long value) {
        putDeep(key, LongValue.valueOf(value));
    }

    public void putDeepLong(String key, long value, boolean force) {
        putDeep(key, LongValue.valueOf(value), force);
    }

    public void putFloat(String key, float value) {
        put(key, FloatValue.valueOf(value));
    }

    public void putDeepFloat(String key, float value) {
        putDeep(key, FloatValue.valueOf(value));
    }

    public void putDeepFloat(String key, float value, boolean force) {
        putDeep(key, FloatValue.valueOf(value), force);
    }

    public void putDouble(String key, double value) {
        put(key, DoubleValue.valueOf(value));
    }

    public void putDeepDouble(String key, double value) {
        putDeep(key, DoubleValue.valueOf(value));
    }

    public void putDeepDouble(String key, double value, boolean force) {
        putDeep(key, DoubleValue.valueOf(value), force);
    }

    public void putString(String key, String value) {
        put(key, StringValue.valueOf(value));
    }

    public void putDeepString(String key, String value) {
        putDeep(key, StringValue.valueOf(value));
    }

    public void putDeepString(String key, String value, boolean force) {
        putDeep(key, StringValue.valueOf(value), force);
    }

    public void putBoolean(String key, boolean value) {
        put(key, ByteValue.valueOf(value));
    }

    public void putDeepBoolean(String key, boolean value) {
        putDeep(key, ByteValue.valueOf(value));
    }

    public void putDeepBoolean(String key, boolean value, boolean force) {
        putDeep(key, ByteValue.valueOf(value), force);
    }

    public void putByteArray(String key, byte[] value) {
        put(key, new ByteArray(value));
    }

    public void putDeepByteArray(String key, byte[] value) {
        putDeep(key, new ByteArray(value));
    }

    public void putDeepByteArray(String key, byte[] value, boolean force) {
        putDeep(key, new ByteArray(value), force);
    }

    public void putIntArray(String key, int[] value) {
        put(key, new IntArray(value));
    }

    public void putDeepIntArray(String key, int[] value) {
        putDeep(key, new IntArray(value));
    }

    public void putDeepIntArray(String key, int[] value, boolean force) {
        putDeep(key, new IntArray(value), force);
    }

    public void putLongArray(String key, long[] value) {
        put(key, new LongArray(value));
    }

    public void putDeepLongArray(String key, long[] value) {
        putDeep(key, new LongArray(value));
    }

    public void putDeepLongArray(String key, long[] value, boolean force) {
        putDeep(key, new LongArray(value), force);
    }

    public void putByteArray(String key, List<? extends Number> value) {
        put(key, new ByteArray(value));
    }

    public void putDeepByteArray(String key, List<? extends Number> value) {
        putDeep(key, new ByteArray(value));
    }

    public void putDeepByteArray(String key, List<? extends Number> value, boolean force) {
        putDeep(key, new ByteArray(value), force);
    }

    public void putIntArray(String key, List<? extends Number> value) {
        put(key, new IntArray(value));
    }

    public void putDeepIntArray(String key, List<? extends Number> value) {
        putDeep(key, new IntArray(value));
    }

    public void putDeepIntArray(String key, List<? extends Number> value, boolean force) {
        putDeep(key, new IntArray(value), force);
    }

    public void putLongArray(String key, List<? extends Number> value) {
        put(key, new LongArray(value));
    }

    public void putDeepLongArray(String key, List<? extends Number> value) {
        putDeep(key, new LongArray(value));
    }

    public void putDeepLongArray(String key, List<? extends Number> value, boolean force) {
        putDeep(key, new LongArray(value), force);
    }

    public ListValue getList(String key, int type) {
        ListValue value = getList(key);
        return value == null || (!value.isEmpty() && type != 0 && value.get(0).getId() != type)
                ? new ListValue()
                : value;
    }

    public void putUUID(String key, UUID value) {
        long most = value.getMostSignificantBits(), least = value.getLeastSignificantBits();
        putIntArray(
                key,
                new int[] {(int) (most >>> 32), (int) most, (int) (least >>> 32), (int) least});
    }

    public UUID getUUID(String key) {
        return getUUID(key, null);
    }

    public UUID getUUIDOrNull(String key) {
        return getUUID(key, null);
    }

    public UUID getUUID(String key, UUID fallback) {
        return uuid(get(key), get(key + "Most"), get(key + "Least"), fallback);
    }

    public UUID getDeepUUID(String key) {
        return getDeepUUID(key, null);
    }

    public UUID getDeepUUIDOrNull(String key) {
        return getDeepUUID(key, null);
    }

    public UUID getDeepUUID(String key, UUID fallback) {
        return uuid(getDeep(key), getDeep(key + "Most"), getDeep(key + "Least"), fallback);
    }

    private static UUID uuid(LegacyNbt value, LegacyNbt most, LegacyNbt least, UUID fallback) {
        if (value instanceof IntArray array) {
            int[] words = array.getAsIntArray();
            return words.length == 4
                    ? new UUID(
                            ((long) words[0] << 32) | (words[1] & 0xffffffffL),
                            ((long) words[2] << 32) | (words[3] & 0xffffffffL))
                    : fallback;
        }
        return most instanceof Numeric high && least instanceof Numeric low
                ? new UUID(high.getAsLong(), low.getAsLong())
                : fallback;
    }
}
