package com.naizo.elementals.core;

import java.util.Locale;
import java.util.function.Function;

/**
 * Looks up player-facing text in the active language, falling back to the built-in English.
 * Every key used here is listed in assets/elementals/lang/en_us.json, so a resource pack (or a
 * renamed copy of en_us.json) can translate the skill tree, abilities, keystones, stats and the
 * tree screen. On a dedicated server the language is English, so server-side calls get the fallback.
 * Core stays plain Java: the game's language is plugged in at startup with {@link #install}.
 *
 * <p>Arguments use Minecraft's {@code %s} and {@code %1$s} placeholders. A lone {@code %} is kept as is,
 * so values such as "+40% Ability Damage" need no escaping; {@code %%} also gives one {@code %}.
 */
public final class Tr {
    private static volatile Function<String, String> language = key -> null;

    private Tr() {
    }

    /** Sets where translations come from: a function that returns null for keys it doesn't know. */
    public static void install(Function<String, String> lookup) {
        language = lookup == null ? key -> null : lookup;
    }

    /**
     * The translation for {@code key}, or {@code fallback} when the active language has none. With no
     * arguments the text comes back as written, so templates such as stat lines keep their %s.
     */
    public static String t(String key, String fallback, Object... args) {
        String pattern = lookup(key);
        String text = pattern == null ? fallback : pattern;
        return args == null || args.length == 0 ? text : format(text, args);
    }

    /** The raw translation for {@code key}, or null. */
    public static String lookup(String key) {
        if (key == null || key.isEmpty()) {
            return null;
        }
        try {
            return language.apply(key);
        } catch (RuntimeException | LinkageError ignored) {
            // Language not ready yet (very early in startup): use the fallback.
            return null;
        }
    }

    /**
     * Text that comes from a skill tree file (node names and flavor). A value that is itself a
     * translation key is translated; otherwise the English text is looked up by its slug, for
     * example "Searing Focus" under {@code skill_tree.elementals.text.searing_focus}.
     */
    public static String treeText(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String direct = lookup(text);
        if (direct != null) {
            return direct;
        }
        String slugged = lookup(treeTextKey(text));
        return slugged == null ? text : slugged;
    }

    public static String treeTextKey(String text) {
        return "skill_tree.elementals.text." + slug(text);
    }

    public static String slug(String text) {
        StringBuilder out = new StringBuilder();
        boolean gap = false;
        for (char ch : text.toLowerCase(Locale.ROOT).toCharArray()) {
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) {
                if (gap && out.length() > 0) {
                    out.append('_');
                }
                out.append(ch);
                gap = false;
            } else if (ch != '\'') {
                gap = true;
            }
        }
        return out.toString();
    }

    /** Fills {@code %s} and {@code %n$s} placeholders without the strictness of String.format. */
    public static String format(String pattern, Object... args) {
        if (pattern == null) {
            return "";
        }
        if (pattern.indexOf('%') < 0) {
            return pattern;
        }
        StringBuilder out = new StringBuilder(pattern.length() + 16);
        int next = 0;
        int i = 0;
        while (i < pattern.length()) {
            char ch = pattern.charAt(i);
            if (ch != '%' || i + 1 >= pattern.length()) {
                out.append(ch);
                i++;
                continue;
            }
            char c1 = pattern.charAt(i + 1);
            if (c1 == '%') {
                out.append('%');
                i += 2;
            } else if (c1 == 's' || c1 == 'd') {
                out.append(arg(args, next++));
                i += 2;
            } else if (Character.isDigit(c1)) {
                int j = i + 1;
                while (j < pattern.length() && Character.isDigit(pattern.charAt(j))) {
                    j++;
                }
                if (j + 1 < pattern.length() && pattern.charAt(j) == '$' && (pattern.charAt(j + 1) == 's' || pattern.charAt(j + 1) == 'd')) {
                    out.append(arg(args, Integer.parseInt(pattern.substring(i + 1, j)) - 1));
                    i = j + 2;
                } else {
                    out.append(ch);
                    i++;
                }
            } else {
                out.append(ch);
                i++;
            }
        }
        return out.toString();
    }

    private static String arg(Object[] args, int index) {
        return args != null && index >= 0 && index < args.length ? String.valueOf(args[index]) : "";
    }

    /**
     * A name that the receiving side translates: the lang key to try first, then the English text
     * (which may itself be a tree text or lang key, see {@link #treeText}).
     */
    public record Ref(String key, String fallback) {
        public String resolve() {
            String translated = lookup(key);
            return translated != null ? translated : treeText(fallback);
        }

        @Override
        public String toString() {
            return fallback;
        }
    }

    /** Resolves {@link Ref} arguments to text in the active language; other arguments pass through. */
    public static Object[] resolve(Object... args) {
        Object[] out = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            out[i] = args[i] instanceof Ref ref ? ref.resolve() : args[i];
        }
        return out;
    }
}
