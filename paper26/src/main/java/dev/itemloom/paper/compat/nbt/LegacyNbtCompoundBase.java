package dev.itemloom.paper.compat.nbt;

import dev.itemloom.paper.compat.script.EscapedPath;
import java.util.*;
import net.minecraft.nbt.*;
import org.bukkit.inventory.ItemStack;

/** Map and shallow typed-access base for {@link LegacyNbt.Compound}. */
abstract class LegacyNbtCompoundBase extends LegacyNbt implements Map<String, LegacyNbt> {
    final Map<String, LegacyNbt> entries = new LinkedHashMap<>();
    LegacyNbtItemStack binding;
    int localEdits;

    LegacyNbtCompoundBase() {
        super(Type.TAG_COMPOUND, null);
    }

    LegacyNbtCompoundBase(CompoundTag tag) {
        this();
        for (String key : tag.keySet()) entries.put(key, wrap(tag.get(key)));
        replaceChildren(List.of(), entries.values());
    }

    @Override
    public CompoundTag copyTag() {
        CompoundTag result = new CompoundTag();
        entries.forEach((key, value) -> result.put(key, value.copyTag()));
        return result;
    }

    @Override
    public Compound clone() {
        return new Compound(copyTag());
    }

    @Override
    public int compareTo(LegacyNbt other) {
        int types = Byte.compare(getId(), other.getId());
        if (types != 0) return types;
        Compound right = (Compound) other;
        int lengths = Integer.compare(size(), right.size());
        if (lengths != 0) return lengths;
        var leftEntries = copyTag().entrySet().iterator();
        var rightEntries = right.copyTag().entrySet().iterator();
        while (leftEntries.hasNext()) {
            var a = leftEntries.next();
            var b = rightEntries.next();
            int keys = a.getKey().compareTo(b.getKey());
            if (keys != 0) return keys;
            int values = wrap(a.getValue()).compareTo(wrap(b.getValue()));
            if (values != 0) return values;
        }
        return 0;
    }

    public void saveTo(ItemStack item) {
        if (binding != null && binding.sameTarget(item)) binding.commit(copyTag(), copyTag());
        else new LegacyNbtItemStack(item).setTag((Compound) this);
    }

    @Override
    public int size() {
        return entries.size();
    }

    @Override
    public boolean isEmpty() {
        return entries.isEmpty();
    }

    @Override
    public boolean containsKey(Object key) {
        return key instanceof String text && containsKey(text);
    }

    public boolean containsKey(String key) {
        return entries.containsKey(key);
    }

    @Override
    public boolean containsValue(Object value) {
        return entries.containsValue(value);
    }

    @Override
    public LegacyNbt get(Object key) {
        return key instanceof String text ? get(text) : null;
    }

    public LegacyNbt get(String key) {
        return entries.get(key);
    }

    @Override
    public LegacyNbt put(String key, LegacyNbt value) {
        Objects.requireNonNull(key, "key");
        LegacyNbt inserted = incoming(value, identities());
        Map<String, LegacyNbt> next = new LinkedHashMap<>(entries);
        LegacyNbt prior = next.put(key, inserted);
        update(next);
        return prior == null ? null : prior.clone();
    }

    public void set(String key, LegacyNbt value) {
        put(key, value);
    }

    @Override
    public LegacyNbt remove(Object key) {
        return key instanceof String text ? remove(text) : null;
    }

    public LegacyNbt remove(String key) {
        if (!entries.containsKey(key)) return null;
        Map<String, LegacyNbt> next = new LinkedHashMap<>(entries);
        LegacyNbt prior = next.remove(key);
        update(next);
        return prior.clone();
    }

    public void delete(String key) {
        remove(key);
    }

    @Override
    public void putAll(Map<? extends String, ? extends LegacyNbt> values) {
        Set<LegacyNbt> selected = identities();
        Map<String, LegacyNbt> next = new LinkedHashMap<>(entries);
        for (var entry : values.entrySet())
            next.put(
                    Objects.requireNonNull(entry.getKey(), "key"),
                    incoming(entry.getValue(), selected));
        update(next);
    }

    @Override
    public void clear() {
        update(Map.of());
    }

    final void update(Map<String, LegacyNbt> next) {
        CompoundTag candidate = new CompoundTag();
        next.forEach((key, value) -> candidate.put(key, value.copyTag()));
        change(
                candidate,
                () -> {
                    replaceChildren(entries.values(), next.values());
                    entries.clear();
                    entries.putAll(next);
                });
    }

    final String keyOf(LegacyNbt child) {
        for (var entry : entries.entrySet()) if (entry.getValue() == child) return entry.getKey();
        throw new IllegalStateException("Detached NBT child");
    }

    private Map<String, LegacyNbt> mapView() {
        return new AbstractMap<>() {
            @Override
            public Set<Entry<String, LegacyNbt>> entrySet() {
                return LegacyNbtCompoundBase.this.entrySet();
            }

            @Override
            public LegacyNbt put(String key, LegacyNbt value) {
                return LegacyNbtCompoundBase.this.put(key, value);
            }
        };
    }

    @Override
    public Set<String> keySet() {
        return mapView().keySet();
    }

    @Override
    public Collection<LegacyNbt> values() {
        return mapView().values();
    }

    @Override
    public Set<Entry<String, LegacyNbt>> entrySet() {
        return new AbstractSet<>() {
            @Override
            public int size() {
                return LegacyNbtCompoundBase.this.size();
            }

            @Override
            public void clear() {
                LegacyNbtCompoundBase.this.clear();
            }

            @Override
            public Iterator<Entry<String, LegacyNbt>> iterator() {
                Iterator<String> keys = new ArrayList<>(copyTag().keySet()).iterator();
                return new Iterator<>() {
                    private String last;
                    private boolean removable;

                    @Override
                    public boolean hasNext() {
                        return keys.hasNext();
                    }

                    @Override
                    public Entry<String, LegacyNbt> next() {
                        String key = keys.next();
                        last = key;
                        removable = true;
                        return new Entry<>() {
                            @Override
                            public String getKey() {
                                return key;
                            }

                            @Override
                            public LegacyNbt getValue() {
                                return get(key);
                            }

                            @Override
                            public LegacyNbt setValue(LegacyNbt value) {
                                return put(key, value);
                            }

                            @Override
                            public boolean equals(Object other) {
                                return other instanceof Entry<?, ?> entry
                                        && Objects.equals(key, entry.getKey())
                                        && Objects.equals(getValue(), entry.getValue());
                            }

                            @Override
                            public int hashCode() {
                                return Objects.hashCode(key) ^ Objects.hashCode(getValue());
                            }
                        };
                    }

                    @Override
                    public void remove() {
                        if (!removable) throw new IllegalStateException();
                        LegacyNbtCompoundBase.this.remove(last);
                        removable = false;
                    }
                };
            }
        };
    }

    public byte getTagType(String key) {
        LegacyNbt value = get(key);
        return value == null ? 0 : value.getId();
    }

    public boolean contains(String key, int type) {
        LegacyNbt value = get(key);
        return value != null
                && (type == Type.TAG_ANY_NUMBER ? value instanceof Numeric : value.getId() == type);
    }

    public LegacyNbt getDeep(String path) {
        return getDeep(path, '.', '\\');
    }

    public LegacyNbt getDeep(String path, char delimiter, char escape) {
        LegacyNbt value = this;
        for (String key : EscapedPath.split(path, delimiter, escape)) {
            if (!(value instanceof Compound compound)) return null;
            value = compound.get(key);
        }
        return value;
    }

    public void putDeep(String path, LegacyNbt value) {
        putDeep(path, value, false);
    }

    public void putDeep(String path, LegacyNbt value, boolean force) {
        putDeep(path, value, force, '.', '\\');
    }

    public void putDeep(String path, LegacyNbt value, boolean force, char delimiter, char escape) {
        Objects.requireNonNull(value, "value");
        List<String> keys = EscapedPath.split(path, delimiter, escape);
        Compound cursor = (Compound) this;
        for (int index = 0; index < keys.size() - 1; index++) {
            LegacyNbt child = cursor.get(keys.get(index));
            if (child != null && !(child instanceof Compound) && !force) return;
            if (!(child instanceof Compound)) {
                final int from = index;
                LegacyNbt inserted = cursor.incoming(value, identities());
                cursor.atomic(
                        candidate -> candidate.writePath(keys, from, inserted.clone()),
                        target -> target.writePath(keys, from, inserted));
                return;
            }
            cursor = (Compound) child;
        }
        cursor.put(keys.getLast(), value);
    }

    final void writePath(List<String> keys, int from, LegacyNbt value) {
        Compound cursor = (Compound) this;
        for (int index = from; index < keys.size() - 1; index++)
            cursor = cursor.getOrCreateCompound(keys.get(index));
        cursor.put(keys.getLast(), value);
    }

    public void deleteDeep(String path) {
        List<String> keys = EscapedPath.split(path, '.', '\\');
        Compound cursor = (Compound) this;
        for (int index = 0; index < keys.size() - 1; index++) {
            if (!(cursor.get(keys.get(index)) instanceof Compound next)) return;
            cursor = next;
        }
        cursor.remove(keys.getLast());
    }

    public Compound coverWith(Compound source) {
        Compound detached = Objects.requireNonNull(source).clone();
        atomic(candidate -> candidate.overlay(detached), target -> target.overlay(detached));
        return (Compound) this;
    }

    final void overlay(Compound source) {
        for (var entry : source.entries.entrySet()) {
            if (get(entry.getKey()) instanceof Compound child
                    && entry.getValue() instanceof Compound added) child.overlay(added);
            else put(entry.getKey(), entry.getValue().clone());
        }
    }

    public byte getByte(String key) {
        return getByte(key, (byte) 0);
    }

    public byte getByte(String key, byte fallback) {
        LegacyNbt value = get(key);
        return value instanceof Numeric n ? n.getAsByte() : fallback;
    }

    public Byte getByteOrNull(String key) {
        LegacyNbt value = get(key);
        return value instanceof Numeric n ? n.getAsByte() : null;
    }

    public short getShort(String key) {
        return getShort(key, (short) 0);
    }

    public short getShort(String key, short fallback) {
        LegacyNbt value = get(key);
        return value instanceof Numeric n ? n.getAsShort() : fallback;
    }

    public Short getShortOrNull(String key) {
        LegacyNbt value = get(key);
        return value instanceof Numeric n ? n.getAsShort() : null;
    }

    public int getInt(String key) {
        return getInt(key, (int) 0);
    }

    public int getInt(String key, int fallback) {
        LegacyNbt value = get(key);
        return value instanceof Numeric n ? n.getAsInt() : fallback;
    }

    public Integer getIntOrNull(String key) {
        LegacyNbt value = get(key);
        return value instanceof Numeric n ? n.getAsInt() : null;
    }

    public long getLong(String key) {
        return getLong(key, (long) 0);
    }

    public long getLong(String key, long fallback) {
        LegacyNbt value = get(key);
        return value instanceof Numeric n ? n.getAsLong() : fallback;
    }

    public Long getLongOrNull(String key) {
        LegacyNbt value = get(key);
        return value instanceof Numeric n ? n.getAsLong() : null;
    }

    public float getFloat(String key) {
        return getFloat(key, (float) 0);
    }

    public float getFloat(String key, float fallback) {
        LegacyNbt value = get(key);
        return value instanceof Numeric n ? n.getAsFloat() : fallback;
    }

    public Float getFloatOrNull(String key) {
        LegacyNbt value = get(key);
        return value instanceof Numeric n ? n.getAsFloat() : null;
    }

    public double getDouble(String key) {
        return getDouble(key, (double) 0);
    }

    public double getDouble(String key, double fallback) {
        LegacyNbt value = get(key);
        return value instanceof Numeric n ? n.getAsDouble() : fallback;
    }

    public Double getDoubleOrNull(String key) {
        LegacyNbt value = get(key);
        return value instanceof Numeric n ? n.getAsDouble() : null;
    }

    public byte[] getByteArray(String key) {
        return getByteArray(key, new byte[0]);
    }

    public byte[] getByteArray(String key, byte[] fallback) {
        LegacyNbt value = get(key);
        return value instanceof ByteArray array ? array.getAsByteArray() : fallback;
    }

    public byte[] getByteArrayOrNull(String key) {
        return getByteArray(key, null);
    }

    public int[] getIntArray(String key) {
        return getIntArray(key, new int[0]);
    }

    public int[] getIntArray(String key, int[] fallback) {
        LegacyNbt value = get(key);
        return value instanceof IntArray array ? array.getAsIntArray() : fallback;
    }

    public int[] getIntArrayOrNull(String key) {
        return getIntArray(key, null);
    }

    public long[] getLongArray(String key) {
        return getLongArray(key, new long[0]);
    }

    public long[] getLongArray(String key, long[] fallback) {
        LegacyNbt value = get(key);
        return value instanceof LongArray array ? array.getAsLongArray() : fallback;
    }

    public long[] getLongArrayOrNull(String key) {
        return getLongArray(key, null);
    }

    public Compound getCompound(String key) {
        return getCompound(key, null);
    }

    public Compound getCompoundOrNull(String key) {
        return getCompound(key, null);
    }

    public Compound getCompound(String key, Compound fallback) {
        LegacyNbt value = get(key);
        return value instanceof Compound typed ? typed : fallback;
    }

    public ListValue getList(String key) {
        return getList(key, null);
    }

    public ListValue getListOrNull(String key) {
        return getList(key, null);
    }

    public ListValue getList(String key, ListValue fallback) {
        LegacyNbt value = get(key);
        return value instanceof ListValue typed ? typed : fallback;
    }

    public String getString(String key) {
        return getString(key, null);
    }

    public String getStringOrNull(String key) {
        return getString(key, null);
    }

    public String getString(String key, String fallback) {
        LegacyNbt value = get(key);
        return value == null ? fallback : value.getAsString();
    }

    public boolean getBoolean(String key) {
        return getBoolean(key, false);
    }

    public Boolean getBooleanOrNull(String key) {
        LegacyNbt value = get(key);
        return value instanceof Numeric n ? n.getAsByte() != 0 : null;
    }

    public boolean getBoolean(String key, boolean fallback) {
        LegacyNbt value = get(key);
        return value instanceof Numeric n ? n.getAsByte() != 0 : fallback;
    }
}
