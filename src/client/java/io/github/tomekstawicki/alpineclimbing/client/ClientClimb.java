package io.github.tomekstawicki.alpineclimbing.client;

import java.util.List;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import io.github.tomekstawicki.alpineclimbing.climbing.ClimbDirection;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbGeometry;
import io.github.tomekstawicki.alpineclimbing.network.ClimbInputPayload;
import io.github.tomekstawicki.alpineclimbing.network.ClimbSyncPayload;

/** The local player's climb: plays back the paths approved by the server and sends key input. */
public final class ClientClimb {
	private static boolean active;
	private static Direction face = Direction.NORTH;
	private static List<Vec3> path = List.of();
	private static int ticks;
	private static int elapsed;
	private static boolean endsAfterPath;
	private static int lockedSlot;
	private static ClimbDirection sent = ClimbDirection.NONE;

	private ClientClimb() {
	}

	public static boolean isActive() {
		return active;
	}

	public static Direction face() {
		return face;
	}

	/** The block being held, or null while moving. */
	public static BlockPos restingAnchor() {
		if (!active || elapsed < ticks || endsAfterPath || path.isEmpty()) {
			return null;
		}

		Vec3 feet = path.getLast();
		double offset = 0.5 + ClimbGeometry.HALF_WIDTH + ClimbGeometry.WALL_GAP;
		return BlockPos.containing(feet.x - face.getStepX() * offset, feet.y + 1.5, feet.z - face.getStepZ() * offset);
	}

	static void receive(Minecraft client, ClimbSyncPayload payload) {
		LocalPlayer player = client.player;

		if (player == null || !payload.climbing() || payload.path().isEmpty()) {
			reset();
			return;
		}

		face = payload.face();

		if (!active) {
			active = true;
			sent = ClimbDirection.NONE;
			lockedSlot = player.getInventory().getSelectedSlot();
			// Forget key presses made before grabbing the wall.
			drain(client.options.keyUp);
			drain(client.options.keyDown);
			drain(client.options.keyLeft);
			drain(client.options.keyRight);
			float yaw = ClimbGeometry.wallYaw(face);
			player.setYRot(yaw);
			player.setYHeadRot(yaw);
		}

		path = payload.path();
		ticks = payload.ticks();
		elapsed = 0;
		endsAfterPath = payload.endsAfterPath();
	}

	static void reset() {
		active = false;
		path = List.of();
		sent = ClimbDirection.NONE;
	}

	/** Replaces vanilla movement for one tick. Called from the travel mixin. */
	public static void move(LocalPlayer player) {
		if (elapsed < ticks) {
			elapsed++;
		}

		Vec3 position = ClimbGeometry.along(path, ticks == 0 ? 1.0 : (double) elapsed / ticks);
		player.setDeltaMovement(Vec3.ZERO);
		player.setPos(position);
		player.setOnGround(false);
		player.setSprinting(false);
		player.resetFallDistance();
		player.setYBodyRot(ClimbGeometry.wallYaw(face));

		if (endsAfterPath && elapsed >= ticks) {
			// Top or ground reached.
			player.setOnGround(true);
			reset();
		}
	}

	static void startTick(Minecraft client) {
		LocalPlayer player = client.player;

		if (!active || player == null) {
			return;
		}

		if (!player.isAlive()) {
			reset();
			return;
		}

		// Dropping or swapping an axe by accident would mean a fall, so these keys are ignored on the wall.
		drain(client.options.keyDrop);
		drain(client.options.keySwapOffhand);

		for (KeyMapping key : client.options.keyHotbarSlots) {
			drain(key);
		}

		player.getInventory().setSelectedSlot(lockedSlot);

		ClimbDirection direction = ClimbDirection.NONE;
		boolean up = pressed(client.options.keyUp);
		boolean down = pressed(client.options.keyDown);
		boolean left = pressed(client.options.keyLeft);
		boolean right = pressed(client.options.keyRight);

		if (client.gui.screen() == null) {
			direction = up ? ClimbDirection.UP : down ? ClimbDirection.DOWN
					: left ? ClimbDirection.LEFT : right ? ClimbDirection.RIGHT : ClimbDirection.NONE;
		}

		if (direction != sent) {
			sent = direction;
			ClientPlayNetworking.send(new ClimbInputPayload(direction.ordinal(), false));
		}
	}

	static void release() {
		if (active) {
			ClientPlayNetworking.send(new ClimbInputPayload(0, true));
		}
	}

	/** Held now, or tapped since the last tick. */
	private static boolean pressed(KeyMapping key) {
		boolean tapped = drain(key);
		return key.isDown() || tapped;
	}

	private static boolean drain(KeyMapping key) {
		boolean any = false;

		while (key.consumeClick()) {
			any = true;
		}

		return any;
	}
}
