package com.naizo.elementals.client;

import com.naizo.elementals.Elementals;
import com.naizo.elementals.compat.Compat;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Key bindings. Defaults avoid vanilla keys, voice chat (V) and RPG Player Skills (K). Minecraft 26.2 and 26.3 edition. */
public final class PowerKeys {
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Compat.id(Elementals.MOD_ID, "powers"));
    public static final KeyMapping OPEN_TREE = new KeyMapping("key.elementals.open_tree", GLFW.GLFW_KEY_I, CATEGORY);
    public static final KeyMapping[] CAST = {
            new KeyMapping("key.elementals.cast_1", GLFW.GLFW_KEY_R, CATEGORY),
            new KeyMapping("key.elementals.cast_2", GLFW.GLFW_KEY_Z, CATEGORY),
            new KeyMapping("key.elementals.cast_3", GLFW.GLFW_KEY_B, CATEGORY),
            new KeyMapping("key.elementals.cast_4", GLFW.GLFW_KEY_H, CATEGORY),
            // Slots 5 to 8 start without a key: every free key is some popular mod's default.
            new KeyMapping("key.elementals.cast_5", InputConstants.UNKNOWN.getValue(), CATEGORY),
            new KeyMapping("key.elementals.cast_6", InputConstants.UNKNOWN.getValue(), CATEGORY),
            new KeyMapping("key.elementals.cast_7", InputConstants.UNKNOWN.getValue(), CATEGORY),
            new KeyMapping("key.elementals.cast_8", InputConstants.UNKNOWN.getValue(), CATEGORY),
    };

    private PowerKeys() {
    }

    public static List<KeyMapping> all() {
        List<KeyMapping> keys = new ArrayList<>();
        keys.add(OPEN_TREE);
        keys.addAll(List.of(CAST));
        return keys;
    }

    /** The key that casts a slot, or an empty string when none is set. */
    public static String castKey(int slot) {
        return CAST[slot].isUnbound() ? "" : CAST[slot].getTranslatedKeyMessage().getString().toUpperCase(Locale.ROOT);
    }

    public static String treeKey() {
        return OPEN_TREE.getTranslatedKeyMessage().getString().toUpperCase(Locale.ROOT);
    }

    public static void tick(Minecraft minecraft) {
        if (minecraft.player == null) {
            return;
        }
        while (OPEN_TREE.consumeClick()) {
            if (minecraft.gui.screen() == null) {
                minecraft.gui.setScreen(new SkillTreeScreen());
            }
        }
        for (int i = 0; i < CAST.length; i++) {
            while (CAST[i].consumeClick()) {
                if (minecraft.gui.screen() == null) {
                    ClientPowers.cast(i);
                }
            }
        }
    }
}
