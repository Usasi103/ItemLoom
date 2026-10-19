package dev.itemloom.paper.binding;

import java.lang.reflect.Method;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/** Optional reflective bridge to Malkuth's durable mailbox; ItemLoom remains standalone. */
public final class MalkuthMailbox implements ForeignMailbox {
    private final Object api;
    private final Method send;
    private final Method successful;
    private final Method uncertain;
    private final boolean stableId;

    private MalkuthMailbox(Object api, Method send, Method successful, Method uncertain, boolean stableId) {
        this.api = api;
        this.send = send;
        this.successful = successful;
        this.uncertain = uncertain;
        this.stableId = stableId;
    }

    public static MalkuthMailbox resolve() {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("Malkuth");
        if (plugin == null || !plugin.isEnabled()) return null;
        try {
            Class<?> entry = Class.forName("kim.hhhhhy.malkuth.Malkuth", false, plugin.getClass().getClassLoader());
            Object api = entry.getMethod("getApi").invoke(null);
            Method send;
            boolean stableId;
            try {
                send = api.getClass().getMethod("sendMailItemResult", String.class, UUID.class, ItemStack.class, int.class, String.class, String.class, String.class);
                stableId = true;
            } catch (NoSuchMethodException missingStableId) {
                send = api.getClass().getMethod("sendMailItemResult", UUID.class, ItemStack.class, int.class, String.class, String.class, String.class);
                stableId = false;
            }
            Class<?> resultType = send.getReturnType();
            Method successful = resultType.getMethod("isSuccessful");
            Method uncertain = resultType.getMethod("isOutcomeUncertain");
            return new MalkuthMailbox(api, send, successful, uncertain, stableId);
        } catch (Throwable failure) {
            return null;
        }
    }

    @Override
    public Outcome enqueue(String deliveryId, UUID recipient, ItemStack item, String sender, String reason) {
        try {
            ItemStack stack = item.clone();
            int amount = Math.max(1, stack.getAmount());
            stack.setAmount(1);
            Object result = stableId
                    ? send.invoke(api, deliveryId, recipient, stack, amount, sender, reason, "")
                    : send.invoke(api, recipient, stack, amount, sender, reason, "");
            if ((Boolean) successful.invoke(result)) return Outcome.ACCEPTED;
            if ((Boolean) uncertain.invoke(result)) return Outcome.UNCERTAIN;
            return Outcome.REJECTED;
        } catch (Throwable failure) {
            return Outcome.UNCERTAIN;
        }
    }
}
