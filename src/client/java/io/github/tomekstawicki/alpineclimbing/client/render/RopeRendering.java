package io.github.tomekstawicki.alpineclimbing.client.render;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

import io.github.tomekstawicki.alpineclimbing.rope.Belay;
import io.github.tomekstawicki.alpineclimbing.rope.BelayManager;
import io.github.tomekstawicki.alpineclimbing.rope.RopeMath;

/**
 * Draws every tied rope with the game's own leash renderer, so that it looks like a lead on an animal:
 * from piton to piton and on to the climber. It sags when slack and is straight under the climber's weight.
 */
public final class RopeRendering {
	private static int drawn;

	private RopeRendering() {
	}

	/** Number of rope segments drawn in the last frame. For the client game test. */
	public static int drawnSegments() {
		return drawn;
	}

	public static void register() {
		LevelRenderEvents.COLLECT_SUBMITS.register(RopeRendering::submit);
	}

	private static void submit(LevelRenderContext context) {
		Minecraft client = Minecraft.getInstance();
		drawn = 0;

		if (client.level == null) {
			return;
		}

		Vec3 camera = context.levelState().cameraRenderState.pos;
		float partialTick = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);

		for (AbstractClientPlayer player : client.level.players()) {
			Belay belay = BelayManager.get(player);

			if (belay == null || player.isSpectator()) {
				continue;
			}

			List<Vec3> points = new ArrayList<>();

			for (BlockPos pos : belay.points()) {
				points.add(RopeMath.point(client.level, pos));
			}

			points.add(player.getPosition(partialTick).add(0, RopeMath.HARNESS - 0.1, 0));

			for (int i = 1; i < points.size(); i++) {
				boolean slack = !(belay.hanging() && i == points.size() - 1);
				leash(context, client.level, camera, points.get(i - 1), points.get(i), slack);
				drawn++;
			}
		}
	}

	private static void leash(LevelRenderContext context, ClientLevel level, Vec3 camera, Vec3 from, Vec3 to,
			boolean slack) {
		EntityRenderState.LeashState leash = new EntityRenderState.LeashState();
		BlockPos fromPos = BlockPos.containing(from);
		BlockPos toPos = BlockPos.containing(to);
		leash.offset = Vec3.ZERO;
		leash.start = from;
		leash.end = to;
		leash.startBlockLight = level.getBrightness(LightLayer.BLOCK, fromPos);
		leash.endBlockLight = level.getBrightness(LightLayer.BLOCK, toPos);
		leash.startSkyLight = level.getBrightness(LightLayer.SKY, fromPos);
		leash.endSkyLight = level.getBrightness(LightLayer.SKY, toPos);
		leash.slack = slack;

		// Relative to the camera, which keeps the numbers small far from the world origin.
		PoseStack poseStack = context.poseStack();
		poseStack.pushPose();
		poseStack.translate(from.x - camera.x, from.y - camera.y, from.z - camera.z);
		context.submitNodeCollector().submitLeash(poseStack, leash);
		poseStack.popPose();
	}
}
