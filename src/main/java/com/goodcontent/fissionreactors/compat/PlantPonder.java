package com.goodcontent.fissionreactors.compat;

import com.goodcontent.fissionreactors.BetterNuclearEngineering;
import com.goodcontent.fissionreactors.Catalog;
import com.google.gson.Gson;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.registration.*;
import net.createmod.ponder.api.scene.*;
import net.createmod.ponder.foundation.PonderIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Client-only reader for the illustrated lessons generated alongside their schematics. */
@Mod.EventBusSubscriber(modid=BetterNuclearEngineering.ID, value=Dist.CLIENT, bus=Mod.EventBusSubscriber.Bus.MOD)
public final class PlantPonder implements PonderPlugin {
    private record Topic(String id, String icon, String title, String description, boolean indexed) {}
    private record Beat(List<int[]> reveal, List<int[]> focus, String text, String color, int turn) {}
    private record Lesson(String id, String title, int size, List<String> items, List<String> tags, List<Beat> beats) {}
    private record Guide(List<Topic> topics, List<Lesson> lessons, Map<String,String> aliases) {}
    private final Guide guide;

    private PlantPonder() {
        try (var in = new InputStreamReader(Objects.requireNonNull(PlantPonder.class.getResourceAsStream(
                "/plant_ponder.json")), StandardCharsets.UTF_8)) {
            guide = new Gson().fromJson(in, Guide.class);
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> PonderIndex.addPlugin(new PlantPonder()));
    }
    @Override public String getModId() { return BetterNuclearEngineering.ID; }

    @Override public void registerTags(PonderTagRegistrationHelper<ResourceLocation> tags) {
        for (Topic topic : guide.topics) {
            var builder = tags.registerTag(Catalog.id(topic.id)).item(Catalog.item(topic.icon))
                    .title(topic.title).description(topic.description);
            if (topic.indexed) builder.addToIndex();
            builder.register();
        }
        for (Lesson lesson : guide.lessons)
            for (String tag : lesson.tags)
                for (String item : lesson.items) tags.addTagToComponent(Catalog.id(item), Catalog.id(tag));
    }

    @Override public void indexExclusions(IndexExclusionHelper exclusions) {
        guide.aliases.keySet().forEach(item -> exclusions.exclude(Catalog.item(item)));
    }

    @Override public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> scenes) {
        Map<String,String> last = new HashMap<>();
        for (Lesson lesson : guide.lessons) {
            var tags = lesson.tags.stream().map(Catalog::id).toArray(ResourceLocation[]::new);
            Set<String> items = new LinkedHashSet<>(lesson.items);
            guide.aliases.forEach((alias, representative) -> {
                if (lesson.items.contains(representative)) items.add(alias);
            });
            for (String item : items) {
                var entry = scenes.addStoryBoard(Catalog.id(item), Catalog.id(lesson.id),
                        (scene, util) -> play(scene, util, lesson), tags);
                String previous = last.put(item, lesson.id);
                if (previous != null) entry.orderAfter(previous);
            }
        }
    }

    private static Selection select(SceneBuildingUtil util, List<int[]> positions) {
        Selection result = null;
        for (int[] p : positions) {
            Selection block = util.select().position(p[0], p[1], p[2]);
            result = result == null ? block : result.add(block);
        }
        return Objects.requireNonNull(result);
    }

    private static void play(SceneBuilder scene, SceneBuildingUtil util, Lesson lesson) {
        scene.title(lesson.id, lesson.title);
        scene.configureBasePlate(0, 0, lesson.size);
        float width = lesson.id.equals("drive") ? 4.7f : lesson.size > 10 ? 6.1f : 5.5f;
        scene.scaleSceneView(Math.min(1f, width / lesson.size));
        scene.showBasePlate();
        scene.idle(8);
        for (Beat beat : lesson.beats) {
            if (beat.turn != 0) {
                scene.rotateCameraY(beat.turn);
                scene.idle(35);
            }
            if (!beat.reveal.isEmpty()) {
                scene.world().showSection(select(util, beat.reveal), Direction.DOWN);
                scene.idle(12);
            }
            if (beat.text.isEmpty()) continue;
            int[] p = beat.focus.get(0);
            int duration = Math.max(65, 25 + beat.text.length());
            scene.overlay().showOutline(PonderPalette.valueOf(beat.color), new Object(), select(util, beat.focus), duration);
            scene.overlay().showText(duration).text(beat.text).attachKeyFrame()
                    .pointAt(Vec3.atCenterOf(new BlockPos(p[0], p[1], p[2])));
            scene.idle(duration + 8);
        }
        if (lesson.id.equals("dry_run")) {
            // Silent, staged punchline in the Ponder world only.
            scene.idle(25);
            scene.world().hideSection(util.select().position(2, 2, 7), Direction.SOUTH);
            scene.idle(28);
            scene.world().destroyBlock(new BlockPos(4, 2, 2));
            for (int x : new int[]{2, 6}) {
                scene.world().setBlock(new BlockPos(x, 2, 4), Blocks.LAVA.defaultBlockState(), true);
                scene.idle(6);
            }
            scene.idle(35);
        }
        scene.markAsFinished();
    }
}
