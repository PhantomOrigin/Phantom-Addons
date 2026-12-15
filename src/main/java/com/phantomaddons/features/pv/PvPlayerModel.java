package com.phantomaddons.features.pv;

import com.mojang.authlib.GameProfile;
//? if <26.3 {
import com.mojang.authlib.yggdrasil.ProfileResult;
//?} else {
/*import com.mojang.authlib.services.ProfileResult;
*///?}
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

final class PvPlayerModel {

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET };

    private final UUID uuid;
    private final String name;
    private volatile PlayerSkin skin;
    private RemotePlayer entity;
    private ItemStack[] pendingArmor;

    private boolean renderBroken;
    private boolean hideCape;

    float yaw = 0f;
    float pitch = 0f;

    private final ItemStack[] lobbyArmor;
    private volatile boolean lookupDone;

    private static final long ENTRANCE_MS = 1500, SKIN_FADE_MS = 1500;
    private static final float SPIN_DEGREES = 720f, START_SIZE = 0.5f;
    private static final float ARM_LIFT = (float) Math.PI / 4f; // half of the way from hanging to level
    private long spinStart, fadeStart; // 0 until started

    private static final java.util.Map<UUID, CompletableFuture<java.util.Optional<PlayerSkin>>> SKINS =
            new java.util.concurrent.ConcurrentHashMap<>();

    PvPlayerModel(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
        this.lobbyArmor = lobbyArmor(uuid);
        var conn = Minecraft.getInstance().getConnection();
        var info = conn != null ? conn.getPlayerInfo(uuid) : null;
        if (info != null) {
            PlayerSkin known = info.getSkin();
            if (known != null && !known.equals(DefaultPlayerSkin.get(uuid))) {
                skin = known;
                lookupDone = true;
                SKINS.putIfAbsent(uuid, CompletableFuture.completedFuture(java.util.Optional.of(known)));
                return;
            }
        }
        CompletableFuture<java.util.Optional<PlayerSkin>> f = skinLookup(uuid, name);
        f.whenComplete((opt, err) -> {
            if (err != null) SKINS.remove(uuid, f);
            else opt.ifPresent(s -> skin = s);
            lookupDone = true;
        });
    }

    private static CompletableFuture<java.util.Optional<PlayerSkin>> skinLookup(UUID uuid, String name) {
        return SKINS.computeIfAbsent(uuid, id -> CompletableFuture
                .supplyAsync(() -> profileFor(id, name), PvItems.LOADER)
                .thenCompose(profile -> Minecraft.getInstance().getSkinManager().get(profile)));
    }

    boolean started() { return spinStart != 0; }

    static void prefetch(UUID uuid, String name) {
        var conn = Minecraft.getInstance().getConnection();
        if (conn != null && conn.getPlayerInfo(uuid) != null) return; // the game already has it
        skinLookup(uuid, name);
    }

    // ── Saved skin references ─────────────────────────────────────────────────
    private static final long SAVED_SKIN_MAX_AGE_MS = 3L * 24 * 60 * 60 * 1000;
    private static final java.util.Map<String, com.google.gson.JsonObject> SAVED = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile boolean savedLoaded;

    private static java.nio.file.Path savedFile() {
        return com.phantomaddons.utils.PhantomPaths.resolve("pv_cache").resolve("skins.json");
    }

    private static synchronized void loadSaved() {
        if (savedLoaded) return;
        savedLoaded = true;
        try {
            if (!java.nio.file.Files.exists(savedFile())) return;
            var root = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(savedFile())).getAsJsonObject();
            long now = System.currentTimeMillis();
            for (var e : root.entrySet()) {
                var o = e.getValue().getAsJsonObject();
                if (now - o.get("savedAt").getAsLong() < SAVED_SKIN_MAX_AGE_MS) SAVED.put(e.getKey(), o);
            }
        } catch (java.io.IOException | RuntimeException ignored) {}
    }

    private static synchronized void save(UUID uuid, com.mojang.authlib.properties.Property textures) {
        var o = new com.google.gson.JsonObject();
        o.addProperty("value", textures.value());
        if (textures.signature() != null) o.addProperty("signature", textures.signature());
        o.addProperty("savedAt", System.currentTimeMillis());
        SAVED.put(uuid.toString(), o);
        var root = new com.google.gson.JsonObject();
        SAVED.forEach(root::add);
        try {
            java.nio.file.Files.createDirectories(savedFile().getParent());
            java.nio.file.Files.writeString(savedFile(), root.toString());
        } catch (java.io.IOException ignored) {}
    }

    private static GameProfile profileFor(UUID id, String name) {
        loadSaved();
        var saved = SAVED.get(id.toString());
        if (saved != null) {
            com.google.common.collect.Multimap<String, com.mojang.authlib.properties.Property> props =
                    com.google.common.collect.LinkedHashMultimap.create();
            props.put("textures", new com.mojang.authlib.properties.Property("textures", saved.get("value").getAsString(),
                    saved.has("signature") ? saved.get("signature").getAsString() : null));
            return new GameProfile(id, name, new com.mojang.authlib.properties.PropertyMap(props));
        }
        ProfileResult result = Minecraft.getInstance().services().sessionService().fetchProfile(id, true);
        if (result == null) return new GameProfile(id, name);
        for (var p : result.profile().properties().get("textures")) { save(id, p); break; }
        return result.profile();
    }

    ItemStack[] lobbyArmor() { return lobbyArmor; }

    private static ItemStack[] lobbyArmor(UUID uuid) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        net.minecraft.world.entity.player.Player p = mc.level.getPlayerByUUID(uuid);
        if (p == null) return null;
        ItemStack[] out = new ItemStack[4];
        boolean any = false;
        for (int i = 0; i < 4; i++) {
            out[i] = p.getItemBySlot(ARMOR_SLOTS[i]).copy();
            any |= !out[i].isEmpty();
        }
        return any ? out : null;
    }

    void setArmor(ItemStack[] armor) {
        pendingArmor = armor;
        if (entity != null) applyArmor();
    }

    void tick() {
        if (entity != null) entity.tickCount++;
    }

    private RemotePlayer entity() {
        if (entity != null) return entity;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        entity = new RemotePlayer(mc.level, new GameProfile(uuid, name)) {
            {
                getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, (byte) 0x7F); // show all skin layers
            }
            @Override public PlayerSkin getSkin() {
                PlayerSkin s = skin;
                if (s == null) return DefaultPlayerSkin.get(uuid);
                if (hideCape) return new PlayerSkin(s.body(), null, null, s.model(), s.secure());
                return s;
            }
        };

        entity.setId(FAKE_ENTITY_ID);
        applyArmor();
        return entity;
    }

    private static final int FAKE_ENTITY_ID = -0x50565;

    private void applyArmor() {
        if (pendingArmor == null) return;
        for (int i = 0; i < 4; i++) entity.setItemSlot(ARMOR_SLOTS[i], pendingArmor[i].copy());
    }

    void render(GuiGraphicsExtractor ctx, int x0, int y0, int x1, int y1, float partialTick, boolean animate) {
        if (renderBroken) return;
        try {
            renderModel(ctx, x0, y0, x1, y1, partialTick, animate);
        } catch (RuntimeException | LinkageError ex) {
            renderBroken = true;
            com.phantomaddons.PhantomAddons.LOGGER.warn("[PV] the player model couldn't be drawn, so it's being left out", ex);
        }
    }

    private void renderModel(GuiGraphicsExtractor ctx, int x0, int y0, int x1, int y1, float partialTick,
                             boolean animate) {
        RemotePlayer e = entity();
        if (e == null) return;

        float spin = 0f, shown = 1f, opacity = 1f, size = 1f, arms = 0f;
        if (animate) {
            long now = net.minecraft.util.Util.getMillis(); // steady frame timer, as the viewer uses
            boolean known = skin != null || lookupDone;
            if (spinStart == 0) {
                spinStart = now;
                if (known) fadeStart = now - SKIN_FADE_MS;
            }
            float t = Math.min(1f, Math.max(0f, (now - spinStart) / (float) ENTRANCE_MS));
            float left = 1f - t;
            spin = SPIN_DEGREES * left * left * left;      // quick at first, slowing to a stop
            opacity = 1f - left * left;
            size = START_SIZE + (1f - START_SIZE) * opacity;
            arms = ARM_LIFT * (float) Math.sin(Math.PI * t); // up, then back down
            if (fadeStart == 0 && known) fadeStart = now;
            shown = fadeStart == 0 ? 0f : PvScreen.ease((now - fadeStart) / (float) SKIN_FADE_MS);
        }
        hideCape = shown < 1f;

        float scale = Math.max(8, (int) ((y1 - y0) / 2.5f)) * size;
        Quaternionf pose = new Quaternionf().rotateZ((float) Math.PI);
        Quaternionf camera = new Quaternionf().rotateX(pitch * ((float) Math.PI / 180f));
        pose.mul(camera);

        EntityRenderState state = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(e).createRenderState(e, partialTick);
        state.shadowPieces.clear();
        state.outlineColor = 0;
        state.nameTag = null;
        state.lightCoords = 0xF000F0;
        if (state instanceof LivingEntityRenderState living) {
            living.bodyRot = 180f + yaw + spin;
            living.yRot = 0f;
            living.xRot = 0f;
            living.boundingBoxWidth /= living.scale;
            living.boundingBoxHeight /= living.scale;
            living.scale = 1f;
        }
        if (state instanceof PvDimmable animated) {
            animated.phantomaddons$setDim(Math.round(255 * (1f - shown)));
            animated.phantomaddons$setHidden(Math.round(255 * (1f - opacity * com.phantomaddons.gui.GuiFade.alpha())));
            animated.phantomaddons$setArmLift(arms);
        }
        Vector3f translation = new Vector3f(0f, state.boundingBoxHeight / 2f + 0.0625f, 0f);
        ctx.entity(state, scale, translation, pose, camera, x0, y0, x1, y1);
    }
}
