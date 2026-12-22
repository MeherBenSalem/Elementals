package com.naizo.elementals.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Plain-Java checks of the tree, allocation rules, stats, progression and build codes. Run by the check task. */
public final class CoreRegression {
    private static int failures;
    private static int checks;

    public static void main(String[] args) {
        SkillTree tree = DefaultTree.build();
        treeShape(tree);
        layout(tree);
        codec(tree);
        allocation(tree);
        stats(tree);
        bridgeBalance(tree);
        progression();
        buildCodes(tree);
        profile();
        config();
        seeds(tree);
        abilitySlots(tree);
        hudLayout();
        System.out.println("CoreRegression: " + checks + " checks, " + failures + " failures, " + tree.size() + " nodes");
        if (failures > 0) {
            System.exit(1);
        }
    }

    static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            failures++;
            System.err.println("FAIL: " + message);
        }
    }

    static void treeShape(SkillTree tree) {
        List<String> problems = tree.validate(AbilityCatalog.all().keySet(), Keystone.all().keySet());
        check(problems.isEmpty(), "default tree validates: " + problems);
        check(tree.size() >= 500, "default tree is large: " + tree.size());
        check(tree.starts().size() == 6, "six start nodes");
        Set<String> abilities = new HashSet<>();
        Set<String> keystones = new HashSet<>();
        int notables = 0;
        for (SkillNode node : tree.nodes()) {
            if (node.ability != null) {
                check(abilities.add(node.ability), "ability appears once: " + node.ability);
            }
            if (node.keystone != null) {
                check(keystones.add(node.keystone), "keystone appears once: " + node.keystone);
            }
            if (node.type == NodeType.NOTABLE) {
                notables++;
            }
            for (String key : node.stats.keySet()) {
                check(Stat.get(key) != null, node.id + " uses known stat " + key);
            }
        }
        check(abilities.equals(AbilityCatalog.all().keySet()), "every ability is in the tree");
        check(keystones.equals(Keystone.all().keySet()), "every keystone is in the tree");
        check(notables >= 48, "plenty of notables: " + notables);
    }

    static void layout(SkillTree tree) {
        List<SkillNode> nodes = new ArrayList<>(tree.nodes());
        double worst = Double.MAX_VALUE;
        String pair = "";
        for (int i = 0; i < nodes.size(); i++) {
            for (int j = i + 1; j < nodes.size(); j++) {
                SkillNode a = nodes.get(i);
                SkillNode b = nodes.get(j);
                double gap = Math.hypot(a.x - b.x, a.y - b.y) - a.type.radius - b.type.radius;
                if (gap < worst) {
                    worst = gap;
                    pair = a.id + " / " + b.id;
                }
            }
        }
        check(worst >= 3, "nodes never overlap (closest gap " + worst + " between " + pair + ")");
        double longest = 0;
        String edge = "";
        for (String[] link : tree.edges()) {
            SkillNode a = tree.get(link[0]);
            SkillNode b = tree.get(link[1]);
            double length = Math.hypot(a.x - b.x, a.y - b.y);
            if (length > longest) {
                longest = length;
                edge = link[0] + " - " + link[1];
            }
        }
        check(longest < 140, "no overly long links (" + longest + " " + edge + ")");
    }

    static void codec(SkillTree tree) {
        String json = TreeCodec.write(tree, true);
        SkillTree copy = TreeCodec.read(json);
        check(copy.size() == tree.size(), "round trip keeps node count");
        check(copy.hash() == tree.hash(), "round trip keeps hash");
        check(copy.edges().size() == tree.edges().size(), "round trip keeps links");
        SkillNode original = tree.get("pyro.start");
        SkillNode read = copy.get("pyro.start");
        check(read.stats.equals(original.stats) && read.x == original.x && read.type == NodeType.START, "round trip keeps node data");
        check(TreeCodec.write(copy, false).equals(TreeCodec.write(tree, false)), "round trip is stable");
        try {
            TreeCodec.read("{\"nodes\":[{\"id\":\"a\",\"links\":[\"missing\"]}]}");
            check(false, "unknown link rejected");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("missing"), "error names the missing node");
        }
    }

    static void allocation(SkillTree tree) {
        Set<String> empty = new LinkedHashSet<>();
        check(tree.canAllocateDirectly(empty, "pyro.start"), "can start at an origin");
        check(!tree.canAllocateDirectly(empty, "pyro.ability.ember_bolt"), "cannot start mid-tree");
        List<String> path = tree.pathTo(empty, "pyro.ability.explosive_orb");
        check(!path.isEmpty() && path.get(0).equals("pyro.start") && path.get(path.size() - 1).equals("pyro.ability.explosive_orb"),
                "path from nothing begins at the nearest start: " + path);
        Set<String> allocated = new LinkedHashSet<>(path);
        check(tree.isValidAllocation(allocated), "path allocation is valid");
        check(!tree.canRemove(allocated, "pyro.start"), "cannot remove the root under other nodes");
        check(tree.canRemove(allocated, "pyro.ability.explosive_orb"), "can remove a leaf");
        Set<String> island = new LinkedHashSet<>(allocated);
        island.add("tide.ability.maelstrom");
        check(!tree.isValidAllocation(island), "disconnected nodes are invalid");
        Set<String> cascade = new LinkedHashSet<>(allocated);
        List<String> removed = tree.removeWithOrphans(cascade, "pyro.ability.ember_bolt");
        check(removed.get(0).equals("pyro.ability.ember_bolt") && removed.size() == allocated.size() - 1, "removing a trunk drops orphans: " + removed);
        check(cascade.equals(Set.of("pyro.start")), "only the root remains");
        List<String> far = tree.pathTo(allocated, "pyro.keystone.pyre_heart");
        check(far.size() > 5 && tree.isValidAllocation(union(allocated, far)), "long paths stay connected");
        List<String> neighbour = tree.pathTo(Set.of("pyro.start"), "storm.start");
        check(neighbour.size() == 3, "neighbouring origins are three steps apart: " + neighbour);
    }

    static Set<String> union(Set<String> a, List<String> b) {
        Set<String> set = new LinkedHashSet<>(a);
        set.addAll(b);
        return set;
    }

    static void stats(SkillTree tree) {
        Set<String> allocated = new LinkedHashSet<>(tree.pathTo(new LinkedHashSet<>(), "pyro.keystone.glass_cannon"));
        StatSheet sheet = StatSheet.of(tree, allocated);
        check(sheet.has(Keystone.GLASS_CANNON), "keystone detected");
        check(sheet.abilities.contains("ember_bolt") && sheet.abilities.contains("inferno_wave"), "abilities detected: " + sheet.abilities);
        double base = StatSheet.of(tree, Set.of("pyro.start")).damageMultiplier(School.PYROMANCY, 0);
        check(Math.abs(base - 1.10) < 1e-9, "start node gives +10% fire: " + base);
        check(sheet.damageMultiplier(School.PYROMANCY, 0) > 1.4, "glass cannon multiplies damage");
        StatSheet capped = new StatSheet();
        capped.totals.put("cooldown_reduction", 400.0);
        check(Math.abs(capped.cooldownMultiplier(50) - 0.5) < 1e-9, "cooldown reduction is capped");
        capped.keystones.add("eternal_tide");
        check(Math.abs(capped.maxEssence(100) - 70) < 1e-9 && capped.essenceRegenPerSecond(4) == 8, "eternal tide halves and doubles");
        check(Stat.describe("fire_damage", 12).equals("+12% Fire Damage"), "percent stat text");
        check(Stat.describe("health_regen", 0.25).equals("+0.25 Health per Second"), "decimal stat text");
        check(Stat.describe("max_health", -3).equals("-3 Max Health"), "negative stat text");
    }

    /** Bridge nodes stay on the scale of their stat (keji_ishikura: Rekindling gave 4 and 10 Health per Second). */
    static void bridgeBalance(SkillTree tree) {
        Map<String, Double> largestElsewhere = new java.util.HashMap<>();
        for (SkillNode node : tree.nodes()) {
            if (!node.id.contains("-")) {
                node.stats.forEach((key, value) -> largestElsewhere.merge(key, value, Math::max));
            }
        }
        int bridges = 0;
        for (SkillNode node : tree.nodes()) {
            if (!node.id.contains("-")) {
                continue;
            }
            bridges++;
            for (Map.Entry<String, Double> stat : node.stats.entrySet()) {
                double largest = largestElsewhere.getOrDefault(stat.getKey(), 0.0);
                // A bridge may be a little stronger than one school's node, never far beyond it.
                check(stat.getValue() <= largest * 2, node.id + " " + stat.getKey() + " " + stat.getValue()
                        + " stays near the largest elsewhere (" + largest + ")");
            }
        }
        check(bridges == 36, "six bridges of three nodes at two radii: " + bridges);
        SkillNode rekindling = tree.get("verd-pyro.outer.notable");
        check(rekindling != null && rekindling.stats.get("health_regen") == 0.4 && rekindling.stats.get("fire_damage") == 10,
                "Rekindling gives 0.4 Health per Second and 10% fire: " + (rekindling == null ? null : rekindling.stats));
        SkillNode rekindlingPath = tree.get("verd-pyro.outer.a");
        check(rekindlingPath != null && rekindlingPath.stats.get("health_regen") == 0.1, "Rekindling path gives 0.1 Health per Second");
    }

    static void progression() {
        PowersConfig config = new PowersConfig();
        PowerProfile profile = new PowerProfile();
        check(Progression.earnedPoints(config, profile, false) == 2, "starting points");
        int gained = Progression.addXp(config, profile, 40 + 52 + 10);
        check(gained == 2 && profile.level == 2 && Math.abs(profile.xp - 10) < 1e-9, "level ups carry remaining xp");
        check(Progression.earnedPoints(config, profile, false) == 4, "levels give points");
        profile.rasLevelCredited = 10;
        check(Progression.earnedPoints(config, profile, false) == 4, "RPG levels ignored without the mod");
        check(Progression.earnedPoints(config, profile, true) == 12, "auto mode replaces Power levels with RPG levels");
        config.rasMode = "add";
        check(Progression.earnedPoints(config, profile, true) == 14, "add mode stacks both");
        config.maxLevel = 3;
        Progression.addXp(config, profile, 100000);
        check(profile.level == 3 && profile.xp == 0, "max level caps");
    }

    static void buildCodes(SkillTree tree) {
        Set<String> allocated = new LinkedHashSet<>(tree.pathTo(new LinkedHashSet<>(), "storm.ability.tempest"));
        String code = BuildCode.encode(tree, allocated);
        check(code.startsWith(BuildCode.PREFIX) && code.length() < 80, "short code: " + code);
        BuildCode.Decoded decoded = BuildCode.decode(tree, code);
        check(decoded.sameTree() && new HashSet<>(decoded.nodes()).equals(allocated), "code round trip");
        try {
            BuildCode.decode(tree, "RSP1-!!!");
            check(false, "damaged code rejected");
        } catch (IllegalArgumentException expected) {
            check(true, "damaged code rejected");
        }
    }

    static void profile() {
        PowerProfile profile = new PowerProfile();
        profile.origin = "pyromancy";
        profile.level = 7;
        profile.allocated.add("pyro.start");
        profile.slots[0] = "ember_bolt";
        profile.cooldowns.put("ember_bolt", 1234L);
        profile.timers.put("undying_grove", 99L);
        PowerProfile copy = PowerProfile.fromJson(profile.toJsonString());
        check(copy.origin.equals("pyromancy") && copy.level == 7 && copy.allocated.contains("pyro.start"), "profile round trip");
        check(copy.slots[0].equals("ember_bolt") && copy.slots[3].isEmpty() && copy.slots.length == PowerProfile.MAX_SLOTS && copy.cooldownReady("ember_bolt") == 1234L, "slots and cooldowns persist");
        check(PowerProfile.fromJson("").level == 0, "empty profile");
    }

    static void config() {
        PowersConfig config = new PowersConfig();
        config.abilityParams.get("meteor").put("damage", 40.0);
        PowersConfig client = PowersConfig.fromClientJson(config.toClientJson());
        check(client.param("meteor", "damage") == 40.0, "client config carries ability params");
        check(config.param("ember_bolt", "cooldown") == 1.5, "default params");
        for (Map.Entry<String, AbilityDef> entry : AbilityCatalog.all().entrySet()) {
            AbilityDef def = entry.getValue();
            check(def.defaults.containsKey("cost") && def.defaults.containsKey("cooldown"), def.id + " has cost and cooldown");
            String text = def.describe(def.defaults);
            check(!text.contains("{"), def.id + " description fills every placeholder: " + text);
        }
    }

    /** Seed, refund, seed again used to add a skill point every time (Roklum). */
    static void seeds(SkillTree tree) {
        PowersConfig config = new PowersConfig();
        PowerProfile profile = new PowerProfile();
        check(Progression.grantOrigin(config, tree, profile, School.PYROMANCY, false), "a seed gives the origin");
        check(profile.allocated.equals(Set.of("pyro.start")) && profile.origin.equals("pyromancy"), "the origin node is allocated");
        check(Progression.availablePoints(config, tree, profile, false) == 2, "the first origin is free");
        check(!Progression.grantOrigin(config, tree, profile, School.TIDECALLING, false), "a second seed does nothing while a path is chosen");
        for (int i = 0; i < 5; i++) {
            profile.allocated.clear();
            profile = PowerProfile.fromJson(profile.toJsonString());
            check(Progression.earnedPoints(config, profile, false) == 3, "refunding keeps the points a player has");
            check(Progression.grantOrigin(config, tree, profile, i % 2 == 0 ? School.TIDECALLING : School.PYROMANCY, false), "a later seed still works");
            check(Progression.earnedPoints(config, profile, false) == 3 && Progression.availablePoints(config, tree, profile, false) == 2,
                    "a later seed gives no extra point");
        }
        PowerProfile broke = new PowerProfile();
        broke.originPointGranted = true;
        broke.bonusPoints = -2;
        check(!Progression.grantOrigin(config, tree, broke, School.PYROMANCY, false) && broke.allocated.isEmpty(), "a later seed needs an unspent point");

        // Saves from 2.1.0 and older have no flag.
        PowerProfile seeded = PowerProfile.fromJson("{\"format\":2,\"origin\":\"pyromancy\",\"bonus_points\":9,\"allocated\":[\"pyro.start\"],\"slots\":[\"\",\"\",\"\",\"\"],\"migrated\":true}");
        check(seeded.originPointGranted && seeded.bonusPoints == 9 && seeded.allocated.contains("pyro.start"), "old saves keep points and nodes, and count as paid");
        seeded.allocated.clear();
        Progression.grantOrigin(config, tree, seeded, School.PYROMANCY, false);
        check(seeded.bonusPoints == 9, "old saves can't repeat the trick");
        PowerProfile bought = PowerProfile.fromJson("{\"format\":2,\"origin\":\"pyromancy\",\"bonus_points\":0,\"allocated\":[\"pyro.start\"]}");
        check(!bought.originPointGranted, "a player who never got a free point can still have it once");
    }

    static void abilitySlots(SkillTree tree) {
        PowersConfig config = new PowersConfig();
        check(config.abilitySlots == 6, "six slots by default");
        config.abilitySlots = 8;
        check(PowersConfig.fromClientJson(config.toClientJson()).abilitySlots == 8, "the client learns the slot count");
        com.google.gson.JsonObject old = config.toClientJson();
        old.remove("ability_slots");
        check(PowersConfig.fromClientJson(old).abilitySlots == 4, "servers before 2.2.0 have four slots");
        old.addProperty("ability_slots", 99);
        check(PowersConfig.fromClientJson(old).abilitySlots == PowerProfile.MAX_SLOTS, "slot count is capped");
        try {
            java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("slots").resolve("remnants").resolve("skills_and_powers");
            java.nio.file.Files.createDirectories(dir);
            java.nio.file.Path file = dir.resolve("general.json");
            java.nio.file.Files.writeString(file, "{\"combat\":{\"global_cooldown_ticks\":9}}");
            List<String> warnings = new ArrayList<>();
            PowersConfig loaded = PowersConfig.load(dir, warnings::add);
            check(loaded.abilitySlots == 6 && loaded.globalCooldownTicks == 9 && warnings.isEmpty(), "existing configs gain the new option and keep theirs");
            check(java.nio.file.Files.readString(file).contains("\"ability_slots\": 6"), "the new option is written to general.json");
            java.nio.file.Files.writeString(file, "{\"combat\":{\"ability_slots\":20}}");
            check(PowersConfig.load(dir, warnings::add).abilitySlots == 8 && warnings.size() == 1, "too many slots warns and uses the most allowed");
        } catch (java.io.IOException ex) {
            check(false, "config files: " + ex);
        }

        // A 2.1.0 save with four full slots and six unlocked abilities.
        Set<String> unlocked = new LinkedHashSet<>(List.of("ember_bolt", "explosive_orb", "ember_shield", "inferno_wave", "meteor", "frost_lance"));
        PowerProfile profile = PowerProfile.fromJson("{\"slots\":[\"meteor\",\"ember_bolt\",\"explosive_orb\",\"ember_shield\"]}");
        profile.fixSlots(unlocked, 6);
        check(List.of(profile.slots).equals(List.of("meteor", "ember_bolt", "explosive_orb", "ember_shield", "inferno_wave", "frost_lance", "", "")),
                "old slots stay put and the new ones fill: " + List.of(profile.slots));
        check(List.of(PowerProfile.fromJson(profile.toJsonString()).slots).equals(List.of(profile.slots)), "all slots are saved");
        profile.fixSlots(unlocked, 4);
        check(List.of(profile.slots).equals(List.of("meteor", "ember_bolt", "explosive_orb", "ember_shield", "", "", "", "")), "fewer slots empties the extra ones");
        unlocked.remove("ember_bolt");
        profile.fixSlots(unlocked, 4);
        check(profile.slots[0].equals("meteor") && profile.slots[1].equals("inferno_wave"), "a refunded ability leaves its slot and the next one takes it");
    }

    static void hudLayout() {
        for (int width : new int[]{320, 378, 427, 480, 640, 960}) {
            for (boolean offhand : new boolean[]{false, true}) {
                for (int shown = 1; shown <= PowerProfile.MAX_SLOTS; shown++) {
                    HudLayout layout = HudLayout.of(width, 240, shown, offhand);
                    boolean inside = true;
                    for (int i = 0; i < shown; i++) {
                        inside &= layout.slotX(i) >= 0 && layout.slotX(i) + HudLayout.SIZE <= width && layout.slotY(i) + HudLayout.SIZE <= 240;
                        boolean overHotbar = layout.slotX(i) < width / 2f + 91 && layout.slotY(i) + HudLayout.SIZE > 240 - 22;
                        inside &= !overHotbar;
                    }
                    check(inside, shown + " slots stay on screen and off the hotbar at width " + width + (offhand ? " with offhand" : ""));
                }
            }
        }
        HudLayout four = HudLayout.of(427, 240, 4, false);
        check(four.rows() == 1 && four.x() == 427 / 2f + 99 && four.y() == 218, "four slots sit where they always did");
        check(HudLayout.of(427, 240, 6, false).rows() == 2, "six slots use two rows on a narrow screen");
        check(HudLayout.of(640, 360, 6, false).rows() == 1, "six slots use one row when there is room");
        String[] slots = {"a", "b", "c", "d", "", "", "", ""};
        check(HudLayout.shown(slots, 6) == 4, "unused extra slots stay hidden");
        slots[5] = "f";
        check(HudLayout.shown(slots, 6) == 6 && HudLayout.shown(slots, 2) == 2, "slots show up to the last one in use");
    }
}
