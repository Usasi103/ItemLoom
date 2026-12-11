package dev.itemloom.paper.compat.nbt;

import dev.itemloom.paper.compat.script.EscapedPath;
import dev.itemloom.paper.nms.NmsItems;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.nbt.*;
import org.bukkit.inventory.ItemStack;

/** Script values own a tree; live roots commit a candidate before publishing local changes. */
public abstract class LegacyNbt implements Comparable<LegacyNbt>, Cloneable {
    private final byte type;
    private final Tag scalar;
    private LegacyNbt parent;

    LegacyNbt(int type, Tag scalar) {
        this.type = (byte) type;
        this.scalar = scalar;
    }

    public final byte getId() {
        return type;
    }

    public final Tag getHandle() {
        return copyTag();
    }

    public Tag copyTag() {
        return scalar.copy();
    }

    public String getAsString() {
        return copyTag().toString();
    }

    public final Object toValue() {
        if (this instanceof Numeric numeric) return numeric.getAsNumber();
        if (this instanceof StringValue string) return string.getAsString();
        if (this instanceof Compound compound) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (String key : compound.copyTag().keySet())
                result.put(key, compound.get(key).toValue());
            return result;
        }
        if (this instanceof CollectionValue<?> collection) {
            List<Object> result = new ArrayList<>();
            for (Object value : collection)
                result.add(value instanceof LegacyNbt nbt ? nbt.toValue() : value);
            return result;
        }
        return getAsString();
    }

    public static Object toValue(Object value) {
        if (value instanceof LegacyNbt nbt) return nbt.toValue();
        if (value instanceof Tag tag) return wrap(tag).toValue();
        throw new IllegalArgumentException("Expected an NBT value");
    }

    @Override
    public LegacyNbt clone() {
        return wrap(copyTag());
    }

    @Override
    public final String toString() {
        return copyTag().toString();
    }

    @Override
    public final int hashCode() {
        return copyTag().hashCode();
    }

    @Override
    public final boolean equals(Object value) {
        return value instanceof LegacyNbt other && copyTag().equals(other.copyTag());
    }

    @Override
    public int compareTo(LegacyNbt other) {
        int types = Byte.compare(type, other.type);
        return types != 0 ? types : getAsString().compareTo(other.getAsString());
    }

    public static LegacyNbt of(Object value) {
        if (value instanceof LegacyNbt nbt) return nbt.clone();
        if (value instanceof Map<?, ?> map) {
            Compound result = new Compound();
            for (var entry : map.entrySet())
                result.put(Objects.requireNonNull(entry.getKey()).toString(), of(entry.getValue()));
            return result;
        }
        if (value instanceof Collection<?> collection) {
            ListValue result = new ListValue();
            for (Object element : collection) result.add(of(element));
            return result;
        }
        return wrap(NmsItems.tag(value));
    }

    public static LegacyNbt wrap(Tag value) {
        if (value == null) return null;
        return switch (value.getId()) {
            case 0 -> End.INSTANCE;
            case 1 -> ByteValue.valueOf(((NumericTag) value).byteValue());
            case 2 -> ShortValue.valueOf(((NumericTag) value).shortValue());
            case 3 -> IntValue.valueOf(((NumericTag) value).intValue());
            case 4 -> LongValue.valueOf(((NumericTag) value).longValue());
            case 5 -> FloatValue.valueOf(((NumericTag) value).floatValue());
            case 6 -> DoubleValue.valueOf(((NumericTag) value).doubleValue());
            case 7 -> new ByteArray(((ByteArrayTag) value).getAsByteArray());
            case 8 -> StringValue.valueOf(value.asString().orElseThrow());
            case 9 -> new ListValue((ListTag) value);
            case 10 -> new Compound((CompoundTag) value);
            case 11 -> new IntArray(((IntArrayTag) value).getAsIntArray());
            case 12 -> new LongArray(((LongArrayTag) value).getAsLongArray());
            default -> throw new IllegalArgumentException("Unsupported NBT type: " + value.getId());
        };
    }

    private boolean mutable() {
        return this instanceof Compound || this instanceof ListValue;
    }

    final LegacyNbt incoming(LegacyNbt value, Set<LegacyNbt> selected) {
        Objects.requireNonNull(value, "value");
        if (!value.mutable()) return value;
        boolean copy =
                value.parent != null
                        || value instanceof Compound compound && compound.binding != null;
        for (LegacyNbt ancestor = this; ancestor != null; ancestor = ancestor.parent)
            copy |= ancestor == value;
        if (!selected.add(value)) copy = true;
        return copy ? value.clone() : value;
    }

    static Set<LegacyNbt> identities() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    final void replaceChildren(Collection<LegacyNbt> before, Collection<LegacyNbt> after) {
        Set<LegacyNbt> retained = identities();
        retained.addAll(after);
        for (LegacyNbt child : before) {
            if (child.mutable() && child.parent == this && !retained.contains(child))
                child.parent = null;
        }
        for (LegacyNbt child : after) if (child.mutable()) child.parent = this;
    }

    final void change(Tag desired, Runnable publish) {
        LegacyNbt cursor = this;
        Tag candidate = desired;
        while (cursor.parent != null) {
            LegacyNbt owner = cursor.parent;
            if (owner instanceof Compound compound) {
                CompoundTag replacement = compound.copyTag();
                replacement.put(compound.keyOf(cursor), candidate);
                candidate = replacement;
            } else {
                ListValue list = (ListValue) owner;
                ListTag replacement = list.copyTag();
                replacement.set(list.indexOfIdentity(cursor), candidate);
                candidate = replacement;
            }
            cursor = owner;
        }
        if (cursor instanceof Compound root && root.binding != null && root.localEdits == 0) {
            root.binding.commit(root.copyTag(), (CompoundTag) candidate);
        }
        publish.run();
    }

    final void atomic(Consumer<Compound> preview, Consumer<Compound> publish) {
        Compound current = (Compound) this;
        Compound candidate = current.clone();
        preview.accept(candidate);
        change(
                candidate.copyTag(),
                () -> {
                    LegacyNbt cursor = current;
                    while (cursor.parent != null) cursor = cursor.parent;
                    Compound root = cursor instanceof Compound compound ? compound : null;
                    if (root != null) root.localEdits++;
                    try {
                        publish.accept(current);
                    } finally {
                        if (root != null) root.localEdits--;
                    }
                });
    }

    public static final class Compound extends LegacyNbtCompoundTyped {
        public Compound() {
            super();
        }

        public Compound(CompoundTag tag) {
            super(tag);
        }

        static Compound live(CompoundTag tag, LegacyNbtItemStack binding) {
            Compound result = new Compound(tag);
            result.binding = binding;
            return result;
        }

        public static Compound createUnsafe(Object value) {
            return value instanceof CompoundTag tag ? new Compound(tag) : null;
        }

        public static final class Unsafe {
            private Unsafe() {}

            public static Compound of(Object value) {
                return new Compound((CompoundTag) value);
            }
        }
    }

    public abstract static class CollectionValue<E> extends LegacyNbtCollectionBase<E> {
        CollectionValue(int type, Tag scalar) {
            super(type, scalar);
        }
    }

    public static final class ListValue extends LegacyNbtListBase {
        public ListValue() {
            super();
        }

        ListValue(ListTag tag) {
            super(tag);
        }
    }

    public abstract static class Numeric extends LegacyNbt {
        private final NumericTag number;

        private Numeric(NumericTag number) {
            super(number.getId(), number);
            this.number = number;
        }

        public final byte getAsByte() {
            return number.byteValue();
        }

        public final short getAsShort() {
            return number.shortValue();
        }

        public final int getAsInt() {
            return number.intValue();
        }

        public final long getAsLong() {
            return number.longValue();
        }

        public final float getAsFloat() {
            return number.floatValue();
        }

        public final double getAsDouble() {
            return number.doubleValue();
        }

        public final Number getAsNumber() {
            return number.box();
        }

        @Override
        public String getAsString() {
            return number.box().toString();
        }
    }

    public static final class ByteValue extends Numeric {
        private ByteValue(byte value) {
            super(ByteTag.valueOf(value));
        }

        public static ByteValue valueOf(byte value) {
            return new ByteValue(value);
        }

        @Override
        public ByteValue clone() {
            return valueOf(getAsByte());
        }

        @Override
        public int compareTo(LegacyNbt other) {
            int types = Byte.compare(getId(), other.getId());
            return types != 0 ? types : Byte.compare(getAsByte(), ((Numeric) other).getAsByte());
        }

        public static ByteValue valueOf(boolean value) {
            return valueOf((byte) (value ? 1 : 0));
        }

        public boolean getAsBoolean() {
            return getAsByte() != 0;
        }
    }

    public static final class ShortValue extends Numeric {
        private ShortValue(short value) {
            super(ShortTag.valueOf(value));
        }

        public static ShortValue valueOf(short value) {
            return new ShortValue(value);
        }

        @Override
        public ShortValue clone() {
            return valueOf(getAsShort());
        }

        @Override
        public int compareTo(LegacyNbt other) {
            int types = Byte.compare(getId(), other.getId());
            return types != 0 ? types : Short.compare(getAsShort(), ((Numeric) other).getAsShort());
        }
    }

    public static final class IntValue extends Numeric {
        private IntValue(int value) {
            super(IntTag.valueOf(value));
        }

        public static IntValue valueOf(int value) {
            return new IntValue(value);
        }

        @Override
        public IntValue clone() {
            return valueOf(getAsInt());
        }

        @Override
        public int compareTo(LegacyNbt other) {
            int types = Byte.compare(getId(), other.getId());
            return types != 0 ? types : Integer.compare(getAsInt(), ((Numeric) other).getAsInt());
        }
    }

    public static final class LongValue extends Numeric {
        private LongValue(long value) {
            super(LongTag.valueOf(value));
        }

        public static LongValue valueOf(long value) {
            return new LongValue(value);
        }

        @Override
        public LongValue clone() {
            return valueOf(getAsLong());
        }

        @Override
        public int compareTo(LegacyNbt other) {
            int types = Byte.compare(getId(), other.getId());
            return types != 0 ? types : Long.compare(getAsLong(), ((Numeric) other).getAsLong());
        }
    }

    public static final class FloatValue extends Numeric {
        private FloatValue(float value) {
            super(FloatTag.valueOf(value));
        }

        public static FloatValue valueOf(float value) {
            return new FloatValue(value);
        }

        @Override
        public FloatValue clone() {
            return valueOf(getAsFloat());
        }

        @Override
        public int compareTo(LegacyNbt other) {
            int types = Byte.compare(getId(), other.getId());
            return types != 0 ? types : Float.compare(getAsFloat(), ((Numeric) other).getAsFloat());
        }
    }

    public static final class DoubleValue extends Numeric {
        private DoubleValue(double value) {
            super(DoubleTag.valueOf(value));
        }

        public static DoubleValue valueOf(double value) {
            return new DoubleValue(value);
        }

        @Override
        public DoubleValue clone() {
            return valueOf(getAsDouble());
        }

        @Override
        public int compareTo(LegacyNbt other) {
            int types = Byte.compare(getId(), other.getId());
            return types != 0
                    ? types
                    : Double.compare(getAsDouble(), ((Numeric) other).getAsDouble());
        }
    }

    public static final class StringValue extends LegacyNbt {
        private final String value;

        private StringValue(String value) {
            super(Type.TAG_STRING, StringTag.valueOf(Objects.requireNonNull(value)));
            this.value = value;
        }

        public static StringValue valueOf(String value) {
            return new StringValue(value);
        }

        @Override
        public String getAsString() {
            return value;
        }

        @Override
        public StringValue clone() {
            return valueOf(value);
        }
    }

    public static final class ByteArray extends CollectionValue<Byte> {
        private final byte[] values;

        public ByteArray(byte[] values) {
            super(Type.TAG_BYTE_ARRAY, new ByteArrayTag(values.clone()));
            this.values = values.clone();
        }

        public ByteArray(List<? extends Number> values) {
            this(numbers(values));
        }

        private static byte[] numbers(List<? extends Number> values) {
            byte[] result = new byte[values.size()];
            for (int index = 0; index < result.length; index++) {
                Number value = values.get(index);
                result[index] = value == null ? 0 : value.byteValue();
            }
            return result;
        }

        public byte[] getAsByteArray() {
            return values.clone();
        }

        public byte getByte(int index) {
            return values[index];
        }

        @Override
        public Byte get(int index) {
            return values[index];
        }

        @Override
        public int size() {
            return values.length;
        }

        @Override
        public Byte set(int index, Byte value) {
            throw new UnsupportedOperationException("NBT arrays are read-only");
        }

        @Override
        public void add(int index, Byte value) {
            throw new UnsupportedOperationException("NBT arrays are read-only");
        }

        @Override
        public Byte remove(int index) {
            throw new UnsupportedOperationException("NBT arrays are read-only");
        }

        @Override
        public String getAsString() {
            return Arrays.toString(values);
        }

        @Override
        public ByteArray clone() {
            return new ByteArray(values);
        }

        @Override
        public int compareTo(LegacyNbt other) {
            int types = Byte.compare(getId(), other.getId());
            if (types != 0) return types;
            ByteArray right = (ByteArray) other;
            int lengths = Integer.compare(size(), right.size());
            return lengths != 0 ? lengths : Arrays.compare(values, right.values);
        }
    }

    public static final class IntArray extends CollectionValue<Integer> {
        private final int[] values;

        public IntArray(int[] values) {
            super(Type.TAG_INT_ARRAY, new IntArrayTag(values.clone()));
            this.values = values.clone();
        }

        public IntArray(List<? extends Number> values) {
            this(numbers(values));
        }

        private static int[] numbers(List<? extends Number> values) {
            int[] result = new int[values.size()];
            for (int index = 0; index < result.length; index++) {
                Number value = values.get(index);
                result[index] = value == null ? 0 : value.intValue();
            }
            return result;
        }

        public int[] getAsIntArray() {
            return values.clone();
        }

        public int getInt(int index) {
            return values[index];
        }

        @Override
        public Integer get(int index) {
            return values[index];
        }

        @Override
        public int size() {
            return values.length;
        }

        @Override
        public Integer set(int index, Integer value) {
            throw new UnsupportedOperationException("NBT arrays are read-only");
        }

        @Override
        public void add(int index, Integer value) {
            throw new UnsupportedOperationException("NBT arrays are read-only");
        }

        @Override
        public Integer remove(int index) {
            throw new UnsupportedOperationException("NBT arrays are read-only");
        }

        @Override
        public String getAsString() {
            return Arrays.toString(values);
        }

        @Override
        public IntArray clone() {
            return new IntArray(values);
        }

        @Override
        public int compareTo(LegacyNbt other) {
            int types = Byte.compare(getId(), other.getId());
            if (types != 0) return types;
            IntArray right = (IntArray) other;
            int lengths = Integer.compare(size(), right.size());
            return lengths != 0 ? lengths : Arrays.compare(values, right.values);
        }
    }

    public static final class LongArray extends CollectionValue<Long> {
        private final long[] values;

        public LongArray(long[] values) {
            super(Type.TAG_LONG_ARRAY, new LongArrayTag(values.clone()));
            this.values = values.clone();
        }

        public LongArray(List<? extends Number> values) {
            this(numbers(values));
        }

        private static long[] numbers(List<? extends Number> values) {
            long[] result = new long[values.size()];
            for (int index = 0; index < result.length; index++) {
                Number value = values.get(index);
                result[index] = value == null ? 0 : value.longValue();
            }
            return result;
        }

        public long[] getAsLongArray() {
            return values.clone();
        }

        public long getLong(int index) {
            return values[index];
        }

        @Override
        public Long get(int index) {
            return values[index];
        }

        @Override
        public int size() {
            return values.length;
        }

        @Override
        public Long set(int index, Long value) {
            throw new UnsupportedOperationException("NBT arrays are read-only");
        }

        @Override
        public void add(int index, Long value) {
            throw new UnsupportedOperationException("NBT arrays are read-only");
        }

        @Override
        public Long remove(int index) {
            throw new UnsupportedOperationException("NBT arrays are read-only");
        }

        @Override
        public String getAsString() {
            return Arrays.toString(values);
        }

        @Override
        public LongArray clone() {
            return new LongArray(values);
        }

        @Override
        public int compareTo(LegacyNbt other) {
            int types = Byte.compare(getId(), other.getId());
            if (types != 0) return types;
            LongArray right = (LongArray) other;
            int lengths = Integer.compare(size(), right.size());
            return lengths != 0 ? lengths : Arrays.compare(values, right.values);
        }
    }

    public static final class End extends LegacyNbt {
        public static final End INSTANCE = new End();

        private End() {
            super(Type.TAG_END, EndTag.INSTANCE);
        }

        public static End instance() {
            return INSTANCE;
        }

        @Override
        public End clone() {
            return INSTANCE;
        }
    }

    public static final class Type {
        private Type() {}

        public static final byte TAG_END = 0;
        public static final byte TAG_BYTE = 1;
        public static final byte TAG_SHORT = 2;
        public static final byte TAG_INT = 3;
        public static final byte TAG_LONG = 4;
        public static final byte TAG_FLOAT = 5;
        public static final byte TAG_DOUBLE = 6;
        public static final byte TAG_BYTE_ARRAY = 7;
        public static final byte TAG_STRING = 8;
        public static final byte TAG_LIST = 9;
        public static final byte TAG_COMPOUND = 10;
        public static final byte TAG_INT_ARRAY = 11;
        public static final byte TAG_LONG_ARRAY = 12;
        public static final byte TAG_ANY_NUMBER = 99;
    }

    public static final class Unsafe {
        private Unsafe() {}

        public static Tag getDelegate(LegacyNbt value) {
            return value.copyTag();
        }

        public static LegacyNbt fromNms(Object value) {
            return wrap((Tag) value);
        }
    }
}
