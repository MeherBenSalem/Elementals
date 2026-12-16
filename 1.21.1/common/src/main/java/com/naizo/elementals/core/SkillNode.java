package com.naizo.elementals.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One node of the skill tree. Mutable while a tree is built, then treated as read-only. */
public final class SkillNode {
    public final String id;
    public String name;
    public NodeType type;
    public School school;
    public double x;
    public double y;
    public String icon;
    public final Map<String, Double> stats = new LinkedHashMap<>();
    /** Ability unlocked by this node, or null. */
    public String ability;
    /** Keystone rule enabled by this node, or null. */
    public String keystone;
    public String flavor = "";
    public int cost = 1;
    public int requiredRasLevel;
    public int requiredPowerLevel;
    public final List<String> onAllocate = new ArrayList<>();
    public final List<String> onRefund = new ArrayList<>();
    final Set<String> links = new LinkedHashSet<>();

    public SkillNode(String id, NodeType type, School school, double x, double y, String name, String icon) {
        this.id = id;
        this.type = type;
        this.school = school;
        this.x = x;
        this.y = y;
        this.name = name;
        this.icon = icon;
    }

    public SkillNode stat(String key, double value) {
        stats.merge(key, value, Double::sum);
        return this;
    }

    public Set<String> links() {
        return Collections.unmodifiableSet(links);
    }

    public boolean isStart() {
        return type == NodeType.START;
    }

    /**
     * The node's name in the active language. Ability and keystone nodes that keep their built-in
     * name use the ability's or keystone's translation; other names are looked up as tree text.
     */
    public String displayName() {
        if (type == NodeType.ABILITY && ability != null) {
            AbilityDef def = AbilityCatalog.get(ability);
            if (def != null && def.name.equals(name)) {
                return def.displayName();
            }
        }
        if (type == NodeType.KEYSTONE && keystone != null) {
            Keystone rule = Keystone.get(keystone);
            if (rule != null && rule.name.equals(name)) {
                return rule.displayName();
            }
        }
        return Tr.treeText(name);
    }

    /** The node's name as a reference the receiving side translates (for server messages). */
    public Tr.Ref nameRef() {
        if (type == NodeType.ABILITY && ability != null) {
            AbilityDef def = AbilityCatalog.get(ability);
            if (def != null && def.name.equals(name)) {
                return def.nameRef();
            }
        }
        if (type == NodeType.KEYSTONE && keystone != null) {
            Keystone rule = Keystone.get(keystone);
            if (rule != null && rule.name.equals(name)) {
                return rule.nameRef();
            }
        }
        return new Tr.Ref(Tr.treeTextKey(name), name);
    }

    /** The node's flavor text in the active language. */
    public String displayFlavor() {
        return Tr.treeText(flavor);
    }

    /** Lines shown in a tooltip for the node's stats. */
    public List<String> statLines() {
        List<String> lines = new ArrayList<>();
        stats.forEach((key, value) -> lines.add(Stat.describe(key, value)));
        return lines;
    }
}
