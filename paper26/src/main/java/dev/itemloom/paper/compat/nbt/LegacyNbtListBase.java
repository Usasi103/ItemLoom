package dev.itemloom.paper.compat.nbt;

import dev.itemloom.paper.compat.script.EscapedPath;
import java.util.*;
import net.minecraft.nbt.*;
import org.bukkit.inventory.ItemStack;

/** List implementation and typed accessors for {@link LegacyNbt.ListValue}. */
abstract class LegacyNbtListBase extends LegacyNbt.CollectionValue<LegacyNbt> {
    final List<LegacyNbt> elements = new ArrayList<>();

    LegacyNbtListBase() {
        super(Type.TAG_LIST, null);
    }

    LegacyNbtListBase(ListTag tag) {
        this();
        for (Tag value : tag) elements.add(wrap(value));
        replaceChildren(List.of(), elements);
    }

    @Override
    public ListTag copyTag() {
        ListTag result = new ListTag();
        for (LegacyNbt value : elements) result.add(value.copyTag());
        return result;
    }

    @Override
    public int size() {
        return elements.size();
    }

    @Override
    public LegacyNbt get(int index) {
        return elements.get(index);
    }

    @Override
    public LegacyNbt set(int index, LegacyNbt value) {
        List<LegacyNbt> next = new ArrayList<>(elements);
        LegacyNbt before = next.set(index, incoming(value, identities()));
        update(next);
        return before.clone();
    }

    @Override
    public void add(int index, LegacyNbt value) {
        addAll(index, List.of(value));
    }

    @Override
    public boolean addAll(int index, Collection<? extends LegacyNbt> values) {
        Objects.checkIndex(index, size() + 1);
        Set<LegacyNbt> selected = identities();
        List<LegacyNbt> additions = new ArrayList<>();
        for (LegacyNbt value : values) additions.add(incoming(value, selected));
        if (additions.isEmpty()) return false;
        List<LegacyNbt> next = new ArrayList<>(elements);
        next.addAll(index, additions);
        update(next);
        return true;
    }

    @Override
    public LegacyNbt remove(int index) {
        List<LegacyNbt> next = new ArrayList<>(elements);
        LegacyNbt before = next.remove(index);
        update(next);
        return before.clone();
    }

    @Override
    public void clear() {
        update(List.of());
    }

    private void update(List<LegacyNbt> next) {
        ListTag candidate = new ListTag();
        for (LegacyNbt value : next) candidate.add(value.copyTag());
        change(
                candidate,
                () -> {
                    replaceChildren(elements, next);
                    elements.clear();
                    elements.addAll(next);
                });
    }

    final int indexOfIdentity(LegacyNbt value) {
        for (int index = 0; index < elements.size(); index++)
            if (elements.get(index) == value) return index;
        throw new IllegalStateException("Detached NBT child");
    }

    @Override
    public ListValue clone() {
        return new ListValue(copyTag());
    }

    @Override
    public int compareTo(LegacyNbt other) {
        int types = Byte.compare(getId(), other.getId());
        if (types != 0) return types;
        ListValue right = (ListValue) other;
        int lengths = Integer.compare(size(), right.size());
        if (lengths != 0) return lengths;
        for (int index = 0; index < size(); index++) {
            int values = get(index).compareTo(right.get(index));
            if (values != 0) return values;
        }
        return 0;
    }

    public Compound addEmptyCompound() {
        return addEmptyCompound(size());
    }

    public Compound addEmptyCompound(int index) {
        Compound value = new Compound();
        add(index, value);
        return value;
    }

    public ListValue addEmptyList() {
        return addEmptyList(size());
    }

    public ListValue addEmptyList(int index) {
        ListValue value = new ListValue();
        add(index, value);
        return value;
    }

    public byte getByte(int index) {
        return getByte(index, (byte) 0);
    }

    public byte getByte(int index, byte fallback) {
        LegacyNbt value = get(index);
        return value instanceof Numeric n ? n.getAsByte() : fallback;
    }

    public Byte getByteOrNull(int index) {
        LegacyNbt value = get(index);
        return value instanceof Numeric n ? n.getAsByte() : null;
    }

    public short getShort(int index) {
        return getShort(index, (short) 0);
    }

    public short getShort(int index, short fallback) {
        LegacyNbt value = get(index);
        return value instanceof Numeric n ? n.getAsShort() : fallback;
    }

    public Short getShortOrNull(int index) {
        LegacyNbt value = get(index);
        return value instanceof Numeric n ? n.getAsShort() : null;
    }

    public int getInt(int index) {
        return getInt(index, (int) 0);
    }

    public int getInt(int index, int fallback) {
        LegacyNbt value = get(index);
        return value instanceof Numeric n ? n.getAsInt() : fallback;
    }

    public Integer getIntOrNull(int index) {
        LegacyNbt value = get(index);
        return value instanceof Numeric n ? n.getAsInt() : null;
    }

    public long getLong(int index) {
        return getLong(index, (long) 0);
    }

    public long getLong(int index, long fallback) {
        LegacyNbt value = get(index);
        return value instanceof Numeric n ? n.getAsLong() : fallback;
    }

    public Long getLongOrNull(int index) {
        LegacyNbt value = get(index);
        return value instanceof Numeric n ? n.getAsLong() : null;
    }

    public float getFloat(int index) {
        return getFloat(index, (float) 0);
    }

    public float getFloat(int index, float fallback) {
        LegacyNbt value = get(index);
        return value instanceof Numeric n ? n.getAsFloat() : fallback;
    }

    public Float getFloatOrNull(int index) {
        LegacyNbt value = get(index);
        return value instanceof Numeric n ? n.getAsFloat() : null;
    }

    public double getDouble(int index) {
        return getDouble(index, (double) 0);
    }

    public double getDouble(int index, double fallback) {
        LegacyNbt value = get(index);
        return value instanceof Numeric n ? n.getAsDouble() : fallback;
    }

    public Double getDoubleOrNull(int index) {
        LegacyNbt value = get(index);
        return value instanceof Numeric n ? n.getAsDouble() : null;
    }

    public byte[] getByteArray(int index) {
        return getByteArray(index, new byte[0]);
    }

    public byte[] getByteArray(int index, byte[] fallback) {
        LegacyNbt value = get(index);
        return value instanceof ByteArray array ? array.getAsByteArray() : fallback;
    }

    public byte[] getByteArrayOrNull(int index) {
        return getByteArray(index, null);
    }

    public int[] getIntArray(int index) {
        return getIntArray(index, new int[0]);
    }

    public int[] getIntArray(int index, int[] fallback) {
        LegacyNbt value = get(index);
        return value instanceof IntArray array ? array.getAsIntArray() : fallback;
    }

    public int[] getIntArrayOrNull(int index) {
        return getIntArray(index, null);
    }

    public long[] getLongArray(int index) {
        return getLongArray(index, new long[0]);
    }

    public long[] getLongArray(int index, long[] fallback) {
        LegacyNbt value = get(index);
        return value instanceof LongArray array ? array.getAsLongArray() : fallback;
    }

    public long[] getLongArrayOrNull(int index) {
        return getLongArray(index, null);
    }

    public Compound getCompound(int index) {
        return getCompound(index, null);
    }

    public Compound getCompoundOrNull(int index) {
        return getCompound(index, null);
    }

    public Compound getCompound(int index, Compound fallback) {
        LegacyNbt value = get(index);
        return value instanceof Compound typed ? typed : fallback;
    }

    public ListValue getList(int index) {
        return getList(index, null);
    }

    public ListValue getListOrNull(int index) {
        return getList(index, null);
    }

    public ListValue getList(int index, ListValue fallback) {
        LegacyNbt value = get(index);
        return value instanceof ListValue typed ? typed : fallback;
    }

    public String getString(int index) {
        return getString(index, null);
    }

    public String getStringOrNull(int index) {
        return getString(index, null);
    }

    public String getString(int index, String fallback) {
        LegacyNbt value = get(index);
        return value == null ? fallback : value.getAsString();
    }

    public boolean getBoolean(int index) {
        return getBoolean(index, false);
    }

    public Boolean getBooleanOrNull(int index) {
        LegacyNbt value = get(index);
        return value instanceof Numeric n ? n.getAsByte() != 0 : null;
    }

    public boolean getBoolean(int index, boolean fallback) {
        LegacyNbt value = get(index);
        return value instanceof Numeric n ? n.getAsByte() != 0 : fallback;
    }

    public Compound getOrCreateCompound(int index) {
        Compound value = getCompound(index);
        if (value != null) return value;
        value = new Compound();
        set(index, value);
        return value;
    }

    public ListValue getOrCreateList(int index) {
        ListValue value = getList(index);
        if (value != null) return value;
        value = new ListValue();
        set(index, value);
        return value;
    }

    public ByteValue addByte(byte value) {
        return addByte(size(), value);
    }

    public ByteValue addByte(int index, byte value) {
        ByteValue inserted = ByteValue.valueOf(value);
        add(index, inserted);
        return inserted;
    }

    public ByteValue setByte(int index, byte value) {
        ByteValue inserted = ByteValue.valueOf(value);
        set(index, inserted);
        return inserted;
    }

    public ShortValue addShort(short value) {
        return addShort(size(), value);
    }

    public ShortValue addShort(int index, short value) {
        ShortValue inserted = ShortValue.valueOf(value);
        add(index, inserted);
        return inserted;
    }

    public ShortValue setShort(int index, short value) {
        ShortValue inserted = ShortValue.valueOf(value);
        set(index, inserted);
        return inserted;
    }

    public IntValue addInt(int value) {
        return addInt(size(), value);
    }

    public IntValue addInt(int index, int value) {
        IntValue inserted = IntValue.valueOf(value);
        add(index, inserted);
        return inserted;
    }

    public IntValue setInt(int index, int value) {
        IntValue inserted = IntValue.valueOf(value);
        set(index, inserted);
        return inserted;
    }

    public LongValue addLong(long value) {
        return addLong(size(), value);
    }

    public LongValue addLong(int index, long value) {
        LongValue inserted = LongValue.valueOf(value);
        add(index, inserted);
        return inserted;
    }

    public LongValue setLong(int index, long value) {
        LongValue inserted = LongValue.valueOf(value);
        set(index, inserted);
        return inserted;
    }

    public FloatValue addFloat(float value) {
        return addFloat(size(), value);
    }

    public FloatValue addFloat(int index, float value) {
        FloatValue inserted = FloatValue.valueOf(value);
        add(index, inserted);
        return inserted;
    }

    public FloatValue setFloat(int index, float value) {
        FloatValue inserted = FloatValue.valueOf(value);
        set(index, inserted);
        return inserted;
    }

    public DoubleValue addDouble(double value) {
        return addDouble(size(), value);
    }

    public DoubleValue addDouble(int index, double value) {
        DoubleValue inserted = DoubleValue.valueOf(value);
        add(index, inserted);
        return inserted;
    }

    public DoubleValue setDouble(int index, double value) {
        DoubleValue inserted = DoubleValue.valueOf(value);
        set(index, inserted);
        return inserted;
    }

    public StringValue addString(String value) {
        return addString(size(), value);
    }

    public StringValue addString(int index, String value) {
        StringValue inserted = StringValue.valueOf(value);
        add(index, inserted);
        return inserted;
    }

    public StringValue setString(int index, String value) {
        StringValue inserted = StringValue.valueOf(value);
        set(index, inserted);
        return inserted;
    }

    public ByteValue addBoolean(boolean value) {
        return addBoolean(size(), value);
    }

    public ByteValue addBoolean(int index, boolean value) {
        ByteValue inserted = ByteValue.valueOf(value);
        add(index, inserted);
        return inserted;
    }

    public ByteValue setBoolean(int index, boolean value) {
        ByteValue inserted = ByteValue.valueOf(value);
        set(index, inserted);
        return inserted;
    }

    public ByteArray addByteArray(byte[] value) {
        return addByteArray(size(), value);
    }

    public ByteArray addByteArray(int index, byte[] value) {
        ByteArray inserted = new ByteArray(value);
        add(index, inserted);
        return inserted;
    }

    public ByteArray setByteArray(int index, byte[] value) {
        ByteArray inserted = new ByteArray(value);
        set(index, inserted);
        return inserted;
    }

    public IntArray addIntArray(int[] value) {
        return addIntArray(size(), value);
    }

    public IntArray addIntArray(int index, int[] value) {
        IntArray inserted = new IntArray(value);
        add(index, inserted);
        return inserted;
    }

    public IntArray setIntArray(int index, int[] value) {
        IntArray inserted = new IntArray(value);
        set(index, inserted);
        return inserted;
    }

    public LongArray addLongArray(long[] value) {
        return addLongArray(size(), value);
    }

    public LongArray addLongArray(int index, long[] value) {
        LongArray inserted = new LongArray(value);
        add(index, inserted);
        return inserted;
    }

    public LongArray setLongArray(int index, long[] value) {
        LongArray inserted = new LongArray(value);
        set(index, inserted);
        return inserted;
    }

    public ByteArray addByteArray(List<? extends Number> value) {
        return addByteArray(size(), value);
    }

    public ByteArray addByteArray(int index, List<? extends Number> value) {
        ByteArray inserted = new ByteArray(value);
        add(index, inserted);
        return inserted;
    }

    public ByteArray setByteArray(int index, List<? extends Number> value) {
        ByteArray inserted = new ByteArray(value);
        set(index, inserted);
        return inserted;
    }

    public IntArray addIntArray(List<? extends Number> value) {
        return addIntArray(size(), value);
    }

    public IntArray addIntArray(int index, List<? extends Number> value) {
        IntArray inserted = new IntArray(value);
        add(index, inserted);
        return inserted;
    }

    public IntArray setIntArray(int index, List<? extends Number> value) {
        IntArray inserted = new IntArray(value);
        set(index, inserted);
        return inserted;
    }

    public LongArray addLongArray(List<? extends Number> value) {
        return addLongArray(size(), value);
    }

    public LongArray addLongArray(int index, List<? extends Number> value) {
        LongArray inserted = new LongArray(value);
        add(index, inserted);
        return inserted;
    }

    public LongArray setLongArray(int index, List<? extends Number> value) {
        LongArray inserted = new LongArray(value);
        set(index, inserted);
        return inserted;
    }
}
