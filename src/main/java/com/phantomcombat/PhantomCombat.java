package com.phantomcombat;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PhantomCombat implements ModInitializer {
    public static final String MOD_ID = "phantomcombat";
    private static final Map<UUID, BattleSession> BATTLES = new ConcurrentHashMap<>();
    private static final Set<UUID> BATTLE_ENTITIES = ConcurrentHashMap.newKeySet();

    @Override
    public void onInitialize() {
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            // Battle participants are temporarily immune to fire damage, without changing their equipment or traits.
            if (BATTLE_ENTITIES.contains(entity.getUuid()) && source.isIn(DamageTypeTags.IS_FIRE)) {
                return false;
            }
            // Nearby wildlife/hostile mobs cannot damage a player while their turn-based battle is active.
            if (entity instanceof ServerPlayerEntity player && BATTLES.containsKey(player.getUuid())
                    && source.getAttacker() != null && !BATTLE_ENTITIES.contains(source.getAttacker().getUuid())) {
                return false;
            }
            return true;
        });

        ServerTickEvents.END_WORLD_TICK.register(world -> {
            for (ServerPlayerEntity player : world.getPlayers()) {
                BattleSession battle = BATTLES.get(player.getUuid());
                if (battle == null || battle.world != world) continue;

                // Clear hostile targets continuously; vanilla AI resumes naturally after /pc end.
                for (MobEntity mob : world.getEntitiesByClass(MobEntity.class,
                        player.getBoundingBox().expand(48.0), mob -> mob.getTarget() == player)) {
                    mob.setTarget(null);
                }

                // Keep battle participants from burning in daylight or from fire blocks.
                clearFire(world, battle.summonId);
                clearFire(world, battle.enemyId);
                if (world.getTime() % 5L == 0L) {
                    updateHealthLabel(world, battle.summonId, "PHANTOM — Zombie");
                    updateHealthLabel(world, battle.enemyId, "ENEMY — Skeleton");
                    player.sendMessage(Text.literal("§cHP " + healthBar(player) + " §f" + Math.ceil(player.getHealth()) + "/" + Math.ceil(player.getMaxHealth())), true);
                }
            }
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(CommandManager.literal("pc")
                .then(CommandManager.literal("start").executes(ctx -> start(ctx.getSource())))
                .then(CommandManager.literal("attack").executes(ctx -> attack(ctx.getSource())))
                .then(CommandManager.literal("skill").executes(ctx -> skill(ctx.getSource())))
                .then(CommandManager.literal("guard").executes(ctx -> guard(ctx.getSource())))
                .then(CommandManager.literal("end").executes(ctx -> end(ctx.getSource())))
                .then(CommandManager.literal("status").executes(ctx -> status(ctx.getSource())))
            )
        );
    }

    private static void updateHealthLabel(ServerWorld world, UUID id, String title) {\n        Entity entity = world.getEntity(id);\n        if (entity instanceof LivingEntity living) {\n            living.setCustomName(Text.literal(title + "  " + healthBar(living) + "  " +\n                    (int) Math.ceil(living.getHealth()) + "/" + (int) Math.ceil(living.getMaxHealth())));\n            living.setCustomNameVisible(true);\n        }\n    }\n\n    private static String healthBar(LivingEntity entity) {\n        float ratio = Math.max(0.0F, Math.min(1.0F, entity.getHealth() / entity.getMaxHealth()));\n        int filled = Math.round(ratio * 10.0F);\n        return "§a" + "█".repeat(filled) + "§7" + "█".repeat(10 - filled);\n    }\n\n    private static void clearFire(ServerWorld world, UUID id) {
        Entity entity = world.getEntity(id);
        if (entity != null && entity.getFireTicks() > 0) entity.setFireTicks(0);
    }

    private static int start(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        UUID id = player.getUuid();
        if (BATTLES.containsKey(id)) {
            source.sendError(Text.literal("Phantom Combat: бой уже идёт. Используй /pc end."));
            return 0;
        }

        ServerWorld world = source.getWorld();
        Vec3d p = player.getPos();
        ZombieEntity zombie = EntityType.ZOMBIE.create(world);
        SkeletonEntity skeleton = EntityType.SKELETON.create(world);
        if (zombie == null || skeleton == null) {
            source.sendError(Text.literal("Не удалось создать мобов для боя."));
            return 0;
        }

        zombie.refreshPositionAndAngles(p.x + 2.0, p.y, p.z, 180.0F, 0.0F);
        zombie.setCustomName(Text.literal("PHANTOM — Zombie"));
        zombie.setCustomNameVisible(true);
        zombie.setAiDisabled(true);
        zombie.setPersistent();
        zombie.setInvulnerable(true);

        skeleton.refreshPositionAndAngles(p.x + 4.0, p.y, p.z, 180.0F, 0.0F);
        skeleton.setCustomName(Text.literal("Training Target"));
        skeleton.setCustomNameVisible(true);
        skeleton.setAiDisabled(true);
        skeleton.setPersistent();

        world.spawnEntity(zombie);
        world.spawnEntity(skeleton);
        BATTLES.put(id, new BattleSession(world, zombie.getUuid(), skeleton.getUuid()));
        BATTLE_ENTITIES.add(zombie.getUuid());
        BATTLE_ENTITIES.add(skeleton.getUuid());
        source.sendFeedback(() -> Text.literal("§cPHANTOM COMBAT §7— БОЙ НАЧАЛСЯ"), false);
        source.sendFeedback(() -> Text.literal("§fПризвана боевая сущность: §aZombie §7| Враг: Skeleton"), false);
        source.sendFeedback(() -> Text.literal("§eКоманды: /pc attack, /pc skill, /pc guard, /pc status, /pc end"), false);
        return 1;
    }

    private static int attack(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        BattleSession battle = BATTLES.get(player.getUuid());
        if (battle == null) return noBattle(source);
        Entity enemy = battle.world.getEntity(battle.enemyId);
        if (enemy == null || !enemy.isAlive()) {
            source.sendFeedback(() -> Text.literal("§aПобеда! Противник повержен. Используй /pc end."), false);
            return 1;
        }
        enemy.damage(battle.world.getDamageSources().playerAttack(player), 6.0F);
        source.sendFeedback(() -> Text.literal("§cATTACK! §fАтака наносит 6 урона Skeleton."), false);
        if (!enemy.isAlive()) source.sendFeedback(() -> Text.literal("§6ONE MORE! §fПротивник повержен."), false);
        return 1;
    }

    private static int skill(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        BattleSession battle = BATTLES.get(player.getUuid());
        if (battle == null) return noBattle(source);
        Entity enemy = battle.world.getEntity(battle.enemyId);
        if (enemy == null || !enemy.isAlive()) {
            source.sendFeedback(() -> Text.literal("§aПротивник уже повержен."), false);
            return 1;
        }
        enemy.damage(battle.world.getDamageSources().playerAttack(player), 10.0F);
        source.sendFeedback(() -> Text.literal("§5SKILL: CLEAVE §f— тестовый навык наносит 10 урона."), false);
        if (!enemy.isAlive()) source.sendFeedback(() -> Text.literal("§6ONE MORE! §fПротивник повержен."), false);
        return 1;
    }

    private static int guard(ServerCommandSource source) {
        BattleSession battle = BATTLES.get(source.getPlayer().getUuid());
        if (battle == null) return noBattle(source);
        battle.guarding = true;
        source.sendFeedback(() -> Text.literal("§bGUARD §f— защита отмечена (пока тестовая заглушка)."), false);
        return 1;
    }

    private static int status(ServerCommandSource source) {
        BattleSession battle = BATTLES.get(source.getPlayer().getUuid());
        if (battle == null) return noBattle(source);
        Entity enemy = battle.world.getEntity(battle.enemyId);
        String state = enemy == null || !enemy.isAlive() ? "побеждён" : "в бою";
        source.sendFeedback(() -> Text.literal("§cPHANTOM COMBAT §7| Zombie призван | Skeleton: " + state), false);
        return 1;
    }

    private static int end(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        BattleSession battle = BATTLES.remove(player.getUuid());
        if (battle == null) return noBattle(source);
        BATTLE_ENTITIES.remove(battle.summonId);
        BATTLE_ENTITIES.remove(battle.enemyId);
        removeEntity(battle.world, battle.summonId);
        removeEntity(battle.world, battle.enemyId);
        source.sendFeedback(() -> Text.literal("§cPHANTOM COMBAT §7— бой завершён."), false);
        return 1;
    }

    private static void removeEntity(ServerWorld world, UUID id) {
        Entity entity = world.getEntity(id);
        if (entity != null) entity.discard();
    }

    private static int noBattle(ServerCommandSource source) {
        source.sendError(Text.literal("Сейчас нет активного боя. Начни его командой /pc start."));
        return 0;
    }

    private static final class BattleSession {
        final ServerWorld world;
        final UUID summonId;
        final UUID enemyId;
        boolean guarding;

        BattleSession(ServerWorld world, UUID summonId, UUID enemyId) {
            this.world = world;
            this.summonId = summonId;
            this.enemyId = enemyId;
        }
    }
}