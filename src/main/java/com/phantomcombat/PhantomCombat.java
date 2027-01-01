package com.phantomcombat;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.ItemStack;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PhantomCombat implements ModInitializer {
    public static final String MOD_ID = "phantomcombat";
    private static final Map<UUID, BattleSession> BATTLES = new ConcurrentHashMap<>();
    private static final Set<UUID> BATTLE_ENTITIES = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> BATTLE_MODE_DISABLED = ConcurrentHashMap.newKeySet();

    @Override
    public void onInitialize() {
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (BATTLE_ENTITIES.contains(entity.getUuid()) && source.isIn(DamageTypeTags.IS_FIRE)) return false;
            if (entity instanceof ServerPlayerEntity player && BATTLES.containsKey(player.getUuid())
                    && source.getAttacker() != null && !BATTLE_ENTITIES.contains(source.getAttacker().getUuid())) return false;
            return true;
        });

        // A real encounter begins from the first successful hit, whichever side lands it.
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (blocked || damageTaken <= 0.0F) return;
            Entity attacker = source.getAttacker();
            if (entity instanceof ServerPlayerEntity player && attacker instanceof MobEntity && !BATTLE_MODE_DISABLED.contains(player.getUuid())) {
                beginEncounter(player, player.getServerWorld(), attacker, false);
            } else if (entity instanceof MobEntity && attacker instanceof ServerPlayerEntity player && !BATTLE_MODE_DISABLED.contains(player.getUuid())) {
                beginEncounter(player, player.getServerWorld(), entity, true);
            }
        });

        ServerTickEvents.END_WORLD_TICK.register(world -> {
            for (ServerPlayerEntity player : world.getPlayers()) {
                BattleSession battle = BATTLES.get(player.getUuid());
                if (battle == null || battle.world != world) continue;
                for (MobEntity mob : world.getEntitiesByClass(MobEntity.class,
                        player.getBoundingBox().expand(48.0), mob -> mob.getTarget() == player)) mob.setTarget(null);
                for (UUID enemyId : battle.enemyIds) clearFire(world, enemyId);
                if (battle.summonId != null) clearFire(world, battle.summonId);
                if (world.getTime() % 5L == 0L) {
                    for (UUID enemyId : battle.enemyIds) updateHealthLabel(world, enemyId, "ENEMY");
                    if (battle.summonId != null) updateHealthLabel(world, battle.summonId, "PHANTOM — " + battle.summonType);
                    player.sendMessage(Text.literal("§cHP " + healthBar(player) + " §f" +
                            Math.ceil(player.getHealth()) + "/" + Math.ceil(player.getMaxHealth())), true);
                }
                boolean anyAlive = battle.enemyIds.stream().anyMatch(id -> {
                    Entity enemy = world.getEntity(id);
                    return enemy instanceof LivingEntity living && living.isAlive();
                });
                if (!anyAlive) finishBattle(player, battle, true);
            }
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(CommandManager.literal("pc")
                .then(CommandManager.literal("start").executes(ctx -> start(ctx.getSource())))
                .then(CommandManager.literal("attack").executes(ctx -> attack(ctx.getSource())))
                .then(CommandManager.literal("summon").then(CommandManager.argument("mob", StringArgumentType.word())
                    .executes(ctx -> summon(ctx.getSource(), StringArgumentType.getString(ctx, "mob")))))
                .then(CommandManager.literal("skill").executes(ctx -> skill(ctx.getSource(), "default")).then(CommandManager.argument("ability", StringArgumentType.word()).executes(ctx -> skill(ctx.getSource(), StringArgumentType.getString(ctx, "ability")))))
                .then(CommandManager.literal("mode").then(CommandManager.literal("on").executes(ctx -> setBattleMode(ctx.getSource(), true))).then(CommandManager.literal("off").executes(ctx -> setBattleMode(ctx.getSource(), false))))
                .then(CommandManager.literal("guard").executes(ctx -> guard(ctx.getSource())))
                .then(CommandManager.literal("end").executes(ctx -> end(ctx.getSource())))
                .then(CommandManager.literal("status").executes(ctx -> status(ctx.getSource())))
            )
        );
    }

    private static void beginEncounter(ServerPlayerEntity player, ServerWorld world, Entity trigger, boolean ambush) {
        if (BATTLES.containsKey(player.getUuid())) return;
        if (!(trigger instanceof MobEntity triggerMob) || !triggerMob.isAlive()) return;
        List<MobEntity> enemies = new ArrayList<>();
        enemies.add(triggerMob);
        world.getEntitiesByClass(MobEntity.class, triggerMob.getBoundingBox().expand(3.0), mob -> mob.isAlive() && mob != triggerMob && mob.squaredDistanceTo(triggerMob) <= 9.0).stream().sorted(Comparator.comparingDouble(mob -> mob.squaredDistanceTo(triggerMob))).limit(3).forEach(enemies::add);

        Map<UUID, Boolean> previousAi = new HashMap<>();
        float yaw = player.getYaw();
        double radians = Math.toRadians(yaw);
        Vec3d forward = new Vec3d(-Math.sin(radians), 0.0, Math.cos(radians));
        Vec3d right = new Vec3d(Math.cos(radians), 0.0, Math.sin(radians));

        for (int i = 0; i < enemies.size(); i++) {
            MobEntity mob = enemies.get(i);
            previousAi.put(mob.getUuid(), mob.isAiDisabled());
            mob.setTarget(null);
            mob.setAiDisabled(true);
            Vec3d destination;
            if (ambush) {
                int row = i / 4;
                int column = i % 4;
                double lateral = (column - (Math.min(enemies.size(), 4) - 1) / 2.0) * 2.0;
                destination = player.getPos().add(forward.multiply(5.0 + row * 2.0)).add(right.multiply(lateral));
            } else {
                double angle = (Math.PI * 2.0 * i / Math.max(1, enemies.size())) - Math.PI / 2.0;
                destination = player.getPos().add(Math.cos(angle) * 3.8, 0.0, Math.sin(angle) * 3.8);
            }
            mob.refreshPositionAndAngles(destination.x, destination.y, destination.z, player.getYaw() + 180.0F, 0.0F);
            mob.setPersistent();
            BATTLE_ENTITIES.add(mob.getUuid());
        }

        BattleSession session = new BattleSession(world, null, enemies.stream().map(Entity::getUuid).toList(), previousAi, false);
        BATTLES.put(player.getUuid(), session);
        String intro = ambush ? "§4[PHANTOM_COMBAT_AMBUSH]" : "§4[PHANTOM_COMBAT_SURROUNDED]";
        player.sendMessage(Text.literal(intro), false);
        player.sendMessage(Text.literal(ambush
                ? "§cAMBUSH! §fТы атаковал первым! Противники выстроились перед тобой."
                : "§cSURROUNDED! §fВраги окружили тебя — они застали тебя врасплох!"), false);
    }

    private static void updateHealthLabel(ServerWorld world, UUID id, String title) {
        Entity entity = world.getEntity(id);
        if (entity instanceof LivingEntity living) {
            living.setCustomName(Text.literal(title + "  " + healthBar(living) + "  " +
                    (int) Math.ceil(living.getHealth()) + "/" + (int) Math.ceil(living.getMaxHealth())));
            living.setCustomNameVisible(true);
        }
    }

    private static String healthBar(LivingEntity entity) {
        float ratio = Math.max(0.0F, Math.min(1.0F, entity.getHealth() / entity.getMaxHealth()));
        int filled = Math.round(ratio * 10.0F);
        return "§a" + "█".repeat(filled) + "§7" + "█".repeat(10 - filled);
    }

    private static void clearFire(ServerWorld world, UUID id) {
        Entity entity = world.getEntity(id);
        if (entity != null && entity.getFireTicks() > 0) entity.setFireTicks(0);
    }

    private static int start(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (BATTLES.containsKey(player.getUuid())) {
            source.sendError(Text.literal("Phantom Combat: бой уже идёт. Используй /pc end."));
            return 0;
        }
        ServerWorld world = source.getWorld();
        Vec3d p = player.getPos();
        ZombieEntity zombie = EntityType.ZOMBIE.create(world);
        SkeletonEntity skeleton = EntityType.SKELETON.create(world);
        if (zombie == null || skeleton == null) return 0;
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
        BATTLES.put(player.getUuid(), new BattleSession(world, zombie.getUuid(), List.of(skeleton.getUuid()), Map.of(skeleton.getUuid(), true), true));
        BATTLE_ENTITIES.add(zombie.getUuid());
        BATTLE_ENTITIES.add(skeleton.getUuid());
        source.sendFeedback(() -> Text.literal("§cPHANTOM COMBAT §7— БОЙ НАЧАЛСЯ"), false);
        source.sendFeedback(() -> Text.literal("§fПризвана боевая сущность: §aZombie §7| Враг: Skeleton"), false);
        source.sendFeedback(() -> Text.literal("§eКоманды: /pc attack, /pc skill, /pc guard, /pc status, /pc end"), false);
        return 1;
    }

    private static int summon(ServerCommandSource source, String mobName) {
        ServerPlayerEntity player = source.getPlayer();
        BattleSession battle = BATTLES.get(player.getUuid());
        if (battle == null) return noBattle(source);
        String type = mobName.toLowerCase();
        if (!type.equals("zombie") && !type.equals("skeleton")) {
            source.sendError(Text.literal("Выбери zombie или skeleton."));
            return 0;
        }
        if (battle.summonId != null) {
            BATTLE_ENTITIES.remove(battle.summonId);
            Entity old = battle.world.getEntity(battle.summonId);
            if (old != null) old.discard();
        }
        MobEntity phantom = type.equals("zombie")
                ? EntityType.ZOMBIE.create(battle.world)
                : EntityType.SKELETON.create(battle.world);
        if (phantom == null) return 0;
        Vec3d pos = player.getPos().add(2.0, 0.0, 1.0);
        phantom.refreshPositionAndAngles(pos.x, pos.y, pos.z, player.getYaw(), 0.0F);
        phantom.setCustomName(Text.literal("PHANTOM — " + (type.equals("zombie") ? "Zombie" : "Skeleton")));
        phantom.setCustomNameVisible(true);
        phantom.setAiDisabled(true);
        phantom.setInvulnerable(true);
        phantom.setPersistent();
        battle.world.spawnEntity(phantom);
        battle.summonId = phantom.getUuid();
        battle.summonType = type.equals("zombie") ? "Zombie" : "Skeleton";
        BATTLE_ENTITIES.add(phantom.getUuid());
        source.sendFeedback(() -> Text.literal("§cPHANTOM §fпризвал: §e" + battle.summonType), false);
        return 1;
    }

    private static LivingEntity firstLivingEnemy(BattleSession battle) {
        for (UUID id : battle.enemyIds) {
            Entity entity = battle.world.getEntity(id);
            if (entity instanceof LivingEntity living && living.isAlive()) return living;
        }
        return null;
    }

    private static int attack(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        BattleSession battle = BATTLES.get(player.getUuid());
        if (battle == null) return noBattle(source);
        LivingEntity enemy = firstLivingEnemy(battle);
        if (enemy == null) {
            source.sendFeedback(() -> Text.literal("§aПобеда! Все противники повержены. Используй /pc end."), false);
            return 1;
        }
        ItemStack held = player.getMainHandStack();
        float attackDamage = (float) player.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE);
        float cooldown = player.getAttackCooldownProgress(0.5F);
        float damage = Math.max(1.0F, attackDamage * (0.2F + 0.8F * cooldown));
        enemy.damage(battle.world.getDamageSources().playerAttack(player), damage);
        String weaponName = held.isEmpty() ? "Кулак" : held.getName().getString();
        source.sendFeedback(() -> Text.literal("§cATTACK! §f" + weaponName + " наносит " +
                String.format(java.util.Locale.ROOT, "%.1f", damage) + " урона."), false);
        if (!enemy.isAlive()) source.sendFeedback(() -> Text.literal("§6ONE MORE! §fПротивник повержен."), false);
        return 1;
    }

    private static int skill(ServerCommandSource source, String ability) {
        ServerPlayerEntity player = source.getPlayer();
        BattleSession battle = BATTLES.get(player.getUuid());
        if (battle == null) return noBattle(source);
        LivingEntity enemy = firstLivingEnemy(battle);
        if (enemy == null) {
            source.sendFeedback(() -> Text.literal("§aВсе противники уже повержены."), false);
            return 1;
        }
        if (battle.summonId == null) {
            source.sendError(Text.literal("Сначала выбери призыв в меню Phantom Combat."));
            return 0;
        }
        String selected = ability.toLowerCase(java.util.Locale.ROOT);
        if (selected.equals("default")) selected = "Skeleton".equals(battle.summonType) ? "piercing_shot" : "power_slam";
        boolean skeleton = "Skeleton".equals(battle.summonType);
        String skillName;
        float damage;
        if (skeleton && selected.equals("piercing_shot")) { skillName = "PIERCING SHOT"; damage = 8.0F; }
        else if (skeleton && selected.equals("bone_volley")) { skillName = "BONE VOLLEY"; damage = 6.0F; }
        else if (!skeleton && selected.equals("power_slam")) { skillName = "POWER SLAM"; damage = 10.0F; }
        else if (!skeleton && selected.equals("ground_break")) { skillName = "GROUND BREAK"; damage = 7.0F; }
        else { source.sendError(Text.literal("Эта способность недоступна для текущего призыва.")); return 0; }
        enemy.damage(battle.world.getDamageSources().playerAttack(player), damage);
        source.sendFeedback(() -> Text.literal("§5SKILL: " + skillName + " §f— " + damage + " урона."), false);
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
        long alive = battle.enemyIds.stream().filter(id -> {
            Entity e = battle.world.getEntity(id);
            return e instanceof LivingEntity living && living.isAlive();
        }).count();
        source.sendFeedback(() -> Text.literal("§cPHANTOM COMBAT §7| Противников осталось: " + alive), false);
        return 1;
    }

    private static int end(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        BattleSession battle = BATTLES.get(player.getUuid());
        if (battle == null) return noBattle(source);
        finishBattle(player, battle, false);
        return 1;
    }

    private static int setBattleMode(ServerCommandSource source, boolean enabled) {
        ServerPlayerEntity player = source.getPlayer();
        if (enabled) {
            BATTLE_MODE_DISABLED.remove(player.getUuid());
            source.sendFeedback(() -> Text.literal("§aPHANTOM COMBAT: автоматические пошаговые бои включены."), false);
        } else {
            BATTLE_MODE_DISABLED.add(player.getUuid());
            BattleSession battle = BATTLES.get(player.getUuid());
            if (battle != null) finishBattle(player, battle, false);
            source.sendFeedback(() -> Text.literal("§ePHANTOM COMBAT: режим пошаговых боёв выключен."), false);
        }
        return 1;
    }

    private static void finishBattle(ServerPlayerEntity player, BattleSession battle, boolean victory) {
        if (!BATTLES.remove(player.getUuid(), battle)) return;
        for (UUID enemyId : battle.enemyIds) {
            BATTLE_ENTITIES.remove(enemyId);
            Entity enemy = battle.world.getEntity(enemyId);
            if (enemy instanceof MobEntity mob) {
                mob.setAiDisabled(battle.previousAi.getOrDefault(enemyId, false));
                if (battle.trainingMode) mob.discard();
            }
        }
        if (battle.summonId != null) {
            BATTLE_ENTITIES.remove(battle.summonId);
            Entity summon = battle.world.getEntity(battle.summonId);
            if (summon != null) summon.discard();
        }
        player.sendMessage(Text.literal("§4[PHANTOM_COMBAT_END]"), false);
        if (victory) player.sendMessage(Text.literal("§aVICTORY! §fВсе противники повержены. Возвращайся к обычному выживанию!"), false);
        else player.sendMessage(Text.literal("§cPHANTOM COMBAT §7— бой завершён."), false);
    }

    private static int noBattle(ServerCommandSource source) {
        source.sendError(Text.literal("Сейчас нет активного боя. Начни его командой /pc start."));
        return 0;
    }

    private static final class BattleSession {
        final ServerWorld world;
        UUID summonId;
        String summonType = "Zombie";
        final List<UUID> enemyIds;
        final Map<UUID, Boolean> previousAi;
        final boolean trainingMode;
        boolean guarding;

        BattleSession(ServerWorld world, UUID summonId, List<UUID> enemyIds, Map<UUID, Boolean> previousAi, boolean trainingMode) {
            this.world = world;
            this.summonId = summonId;
            this.enemyIds = new ArrayList<>(enemyIds);
            this.previousAi = new HashMap<>(previousAi);
            this.trainingMode = trainingMode;
        }
    }
}
