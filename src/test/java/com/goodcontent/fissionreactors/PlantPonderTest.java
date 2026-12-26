package com.goodcontent.fissionreactors;

import com.google.gson.Gson;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class PlantPonderTest {
    private record Topic(String id, String icon, boolean indexed) {}
    private record Lesson(String id, List<String> items, List<String> tags, List<Beat> beats) {}
    private record Beat(List<List<Integer>> reveal, List<List<Integer>> focus, String text) {}
    private record Guide(List<Topic> topics, List<Lesson> lessons, Map<String,String> aliases) {}

    private static Guide guide() throws IOException {
        try (var in = new InputStreamReader(Objects.requireNonNull(PlantPonderTest.class
                .getResourceAsStream("/plant_ponder.json")), StandardCharsets.UTF_8)) {
            return new Gson().fromJson(in, Guide.class);
        }
    }

    @Test void everyComponentHasAnIndexRouteAndEachCoolerOpensItsOwnExample() throws IOException {
        Guide guide = guide();
        Set<String> tags = new HashSet<>(), items = new HashSet<>();
        for (var topic : guide.topics) {
            if (topic.indexed) tags.add(topic.id);
            assertTrue(guide.lessons.stream().anyMatch(l -> l.tags.contains(topic.id) && l.items.contains(topic.icon)), topic.id);
        }
        boolean changed;
        do {
            changed = false;
            for (var lesson : guide.lessons) {
                if (Collections.disjoint(lesson.tags, tags) && Collections.disjoint(lesson.items, items)) continue;
                changed |= tags.addAll(lesson.tags);
                changed |= items.addAll(lesson.items);
            }
        } while (changed);
        assertTrue(items.containsAll(Catalog.DATA.blocks().keySet()));
        assertTrue(items.containsAll(guide.aliases.values()));
        for (String id : Catalog.DATA.cooling().keySet()) {
            var first = guide.lessons.stream().filter(l -> l.items.contains(id)).findFirst().orElseThrow();
            assertEquals("place_" + id, first.id);
            if (!Catalog.DATA.cooling().get(id).coolant().isEmpty()) assertTrue(first.items.contains(id+"_port"));
        }
    }

    @Test void eachControllerHasTheSameLearningOrderAndContextualLandings() throws IOException {
        Guide guide = guide();
        for (var entry : Map.of("sfr", "solid_fuel", "msr", "molten_salt", "pbr", "pebble_bed").entrySet()) {
            String family = entry.getKey();
            String controller = entry.getValue()+"_fission_controller";
            var curriculum = guide.lessons.stream().filter(l -> l.items.contains(controller)).toList();
            assertEquals(List.of("build", "ports", "run", "stop", "tour"), curriculum.stream()
                    .map(Lesson::id).filter(id -> id.startsWith(family+"_")).map(id -> id.substring(4)).toList());
            for (var route : Map.of(family,"build", "ports","ports", "safety","stop", "plants","tour").entrySet()) {
                var landing = curriculum.stream().filter(l -> l.tags.contains(route.getKey())).findFirst().orElseThrow();
                assertEquals(family+"_"+route.getValue(), landing.id);
            }
        }
    }

    @Test void everyRevealExistsAndEveryCaptionPointsAtVisibleBlocks() throws IOException {
        for (var lesson : guide().lessons) {
            var path = "/assets/fission_reactors/ponder/" + lesson.id + ".nbt";
            Set<List<Integer>> available = new HashSet<>(), visible = new HashSet<>();
            try (var in = Objects.requireNonNull(getClass().getResourceAsStream(path), path)) {
                var stage = NbtIo.readCompressed(in);
                var blocks = stage.getList("blocks", Tag.TAG_COMPOUND);
                for (int i = 0; i < blocks.size(); i++) {
                    var pos = blocks.getCompound(i).getList("pos", Tag.TAG_INT);
                    if (pos.getInt(1) > 0) available.add(List.of(pos.getInt(0),pos.getInt(1),pos.getInt(2)));
                }
            }
            for (var beat : lesson.beats) {
                for (var pos : beat.reveal) assertTrue(available.contains(pos) && visible.add(pos), path);
                assertTrue(visible.containsAll(beat.focus), path);
                if (!beat.text.isEmpty()) assertFalse(beat.focus.isEmpty(), path);
            }
            assertFalse(visible.isEmpty(), path);
        }
    }
}
