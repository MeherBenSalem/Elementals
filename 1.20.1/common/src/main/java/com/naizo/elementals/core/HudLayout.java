package com.naizo.elementals.core;

/** Where the ability bar goes on the game HUD, in GUI pixels. Plain arithmetic, so it can be tested. */
public record HudLayout(float x, float y, int columns, int rows) {
    public static final float SIZE = 20;
    public static final float GAP = 2;

    /**
     * Right of the hotbar in one row when it fits, then in two rows, and above the hotbar as a last resort.
     *
     * @param shown       slots to draw
     * @param offhandRight true when the vanilla offhand slot is drawn right of the hotbar
     */
    public static HudLayout of(int width, int height, int shown, boolean offhandRight) {
        float right = width / 2f + 91 + 8 + (offhandRight ? 29 : 0);
        float bottom = height - 22;
        if (right + span(shown) <= width - 4) {
            return new HudLayout(right, bottom, shown, 1);
        }
        int half = (shown + 1) / 2;
        if (shown > 4 && right + span(half) <= width - 4) {
            return new HudLayout(right, bottom - SIZE - GAP, half, 2);
        }
        return new HudLayout(width / 2f - span(shown) / 2f, bottom - 44, shown, 1);
    }

    /** Slots worth drawing: the usual four, plus any further slot up to the last one in use. */
    public static int shown(String[] slots, int usable) {
        int shown = Math.min(4, usable);
        for (int i = shown; i < Math.min(usable, slots.length); i++) {
            if (!slots[i].isEmpty()) {
                shown = i + 1;
            }
        }
        return shown;
    }

    public float slotX(int slot) {
        return x + (slot % columns) * (SIZE + GAP);
    }

    public float slotY(int slot) {
        return y + (slot / columns) * (SIZE + GAP);
    }

    public float width() {
        return span(columns);
    }

    private static float span(int slots) {
        return slots * SIZE + (slots - 1) * GAP;
    }
}
