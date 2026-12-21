package amaguri.everest.pack;

import amaguri.everest.rescue.Rescue;
import com.mojang.serialization.Codec;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * W12 リュック。登録（attachment・ブロック・メニュー）と、下ろす／背負う／開くの本体ロジック。
 * イベントのつなぎは PackEvents、持ち物制限は Restrictions。
 */
public final class Backpacks {
	public static final String NS = "everest";
	private static final Logger LOGGER = LoggerFactory.getLogger("everest-pack");

	/** 初期の中身（W10/W11 のアイテム ID）。未登録の ID は飛ばす。 */
	public static final String[] STARTER_ITEMS = {"gas_burner", "kocher", "tent", "first_aid_kit"};

	/** 背負っている間の中身（永続）。置いている間はブロックエンティティが持つので、ここは空になる。 */
	public static final AttachmentType<PackContents> CONTENTS = AttachmentRegistry.create(id("backpack_contents"), b -> b
		.persistent(PackContents.CODEC).copyOnDeath().initializer(PackContents::new));
	/** 背負っているか（全員に同期）。 */
	public static final AttachmentType<Boolean> WORN = AttachmentRegistry.create(id("backpack_worn"), b -> b
		.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** リュックの色（全員に同期）。 */
	public static final AttachmentType<DyeColor> COLOR = AttachmentRegistry.create(id("backpack_color"), b -> b
		.persistent(DyeColor.CODEC).copyOnDeath().syncWith(DyeColor.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** 下ろした場所（永続）。倒れた本人が開くとき、離れた所のリュックを呼び戻すのに使う。 */
	public static final AttachmentType<GlobalPos> PLACED_AT = AttachmentRegistry.create(id("backpack_placed_at"), b -> b
		.persistent(GlobalPos.CODEC).copyOnDeath());
	/** 倒れていて自分で手当てできる（ソロ・全滅）。サーバーが毎 tick 更新し、本人のクライアントへ同期する。 */
	public static final AttachmentType<Boolean> SELF_TREAT = AttachmentRegistry.create(id("backpack_self_treat"), b -> b
		.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	public static final BackpackBlock BLOCK = registerBlock();
	public static final BlockEntityType<BackpackBlockEntity> BLOCK_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, id("backpack"),
		FabricBlockEntityTypeBuilder.create(BackpackBlockEntity::new, BLOCK).build());
	public static final ExtendedMenuType<BackpackMenu, Integer> MENU = Registry.register(
		BuiltInRegistries.MENU, id("backpack"),
		new ExtendedMenuType<BackpackMenu, Integer>(BackpackMenu::new, ByteBufCodecs.VAR_INT));

	private Backpacks() {}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(NS, path);
	}

	private static BackpackBlock registerBlock() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id("backpack"));
		BlockBehaviour.Properties props = BlockBehaviour.Properties.of()
			.noCollision().noOcclusion().strength(-1.0F, 3600000.0F).sound(SoundType.WOOL)
			.pushReaction(PushReaction.BLOCK).noLootTable().setId(key);
		return Registry.register(BuiltInRegistries.BLOCK, key, new BackpackBlock(props));
	}

	/** 入口（Everest.onInitialize から）。 */
	public static void init() {
		PackEvents.init();
		PackCommand.init();
	}

	// ---- 状態 ----

	public static boolean isWorn(Player p) {
		return p.getAttachedOrElse(WORN, false);
	}

	public static DyeColor colorOf(Player p) {
		return p.getAttachedOrElse(COLOR, DyeColor.RED);
	}

	/** 背負っている間の中身（なければ作る）。 */
	public static PackContents contentsOf(Player p) {
		return p.getAttachedOrCreate(CONTENTS);
	}

	// ---- 初期の中身 ----

	/** 初回参加時に呼ぶ: リュックを背負わせ、初期の中身を入れ、色を割り当てる。 */
	public static void giveStarterKit(ServerPlayer p) {
		PackContents c = contentsOf(p);
		c.clearContent();
		int slot = 0;
		for (String name : STARTER_ITEMS) {
			Optional<Item> item = BuiltInRegistries.ITEM.getOptional(id(name));
			if (item.isPresent()) {
				c.setItem(slot++, new ItemStack(item.get()));
			} else {
				LOGGER.warn("初期の中身のアイテムが未登録: {}", id(name));
			}
		}
		p.setAttached(WORN, true);
		if (!p.hasAttached(COLOR)) {
			p.setAttached(COLOR, PackColors.assignFor(p));
		}
	}

	// ---- 下ろす・背負い直す ----

	/** リュックを下ろす先を選ぶ: 向いている先 → 足元 → 後ろ の順で、置き換えできて足場のある所。 */
	public static BlockPos choosePlacePos(ServerPlayer p) {
		ServerLevel level = p.level();
		BlockPos feet = p.blockPosition();
		Direction f = p.getDirection();
		BlockPos[] cands = {feet.relative(f), feet, feet.relative(f.getOpposite())};
		for (BlockPos pos : cands) {
			if (level.getBlockState(pos).canBeReplaced() && !level.getBlockState(pos.below()).isAir()) {
				return pos;
			}
		}
		for (BlockPos pos : cands) {
			if (level.getBlockState(pos).canBeReplaced()) {
				return pos;
			}
		}
		return null;
	}

	/** リュックを pos に下ろす。外側は facing を向く。成功すれば true。 */
	public static boolean putDown(ServerPlayer p, BlockPos pos, Direction facing) {
		if (!isWorn(p)) {
			return false;
		}
		ServerLevel level = p.level();
		if (!level.getBlockState(pos).canBeReplaced()) {
			return false;
		}
		BlockState state = BLOCK.defaultBlockState()
			.setValue(BackpackBlock.FACING, facing).setValue(BackpackBlock.COLOR, colorOf(p));
		if (!level.setBlock(pos, state, Block.UPDATE_ALL)) {
			return false;
		}
		if (level.getBlockEntity(pos) instanceof BackpackBlockEntity be) {
			be.setOwner(p.getUUID());
			be.contents().copyFrom(contentsOf(p));
		}
		contentsOf(p).clearContent();
		p.setAttached(WORN, false);
		p.setAttached(PLACED_AT, GlobalPos.of(level.dimension(), pos.immutable()));
		level.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 0.8F, 1.0F);
		return true;
	}

	/** 下ろしたリュックを背負い直す（下ろした本人のみ）。 */
	public static boolean pickUp(ServerPlayer p, BlockPos pos) {
		return pickUp(p, p.level(), pos);
	}

	private static boolean pickUp(ServerPlayer p, ServerLevel level, BlockPos pos) {
		if (isWorn(p) || !(level.getBlockEntity(pos) instanceof BackpackBlockEntity be)) {
			return false;
		}
		if (!p.getUUID().equals(be.owner())) {
			return false;
		}
		contentsOf(p).copyFrom(be.contents());
		be.contents().clearContent();
		level.removeBlock(pos, false);
		p.setAttached(WORN, true);
		p.removeAttached(PLACED_AT);
		level.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 0.8F, 1.2F);
		return true;
	}

	public static boolean isOwner(Player p, BlockPos pos) {
		return p.level().getBlockEntity(pos) instanceof BackpackBlockEntity be && p.getUUID().equals(be.owner());
	}

	// ---- 開く ----

	/**
	 * viewer が target の背中のリュックを開けるか。自分のは開けない。背中側 = 相手の向き（体の向き）との角度差が 90° 以内。
	 */
	public static boolean canOpenWorn(Player viewer, Player target) {
		if (viewer == target || target.isSpectator() || !isWorn(target)) {
			return false;
		}
		return isBehind(target.getX(), target.getZ(), target.yBodyRot, viewer.getX(), viewer.getZ());
	}

	/** 相手（tx,tz, 体の向き bodyYawDeg）から見て、(vx,vz) が背中側の半円（真後ろから 90° 以内）にあるか。 */
	public static boolean isBehind(double tx, double tz, float bodyYawDeg, double vx, double vz) {
		double yaw = Math.toRadians(bodyYawDeg);
		double backX = Math.sin(yaw);   // 前向きは (-sin, cos)。背中側はその逆
		double backZ = -Math.cos(yaw);
		return (vx - tx) * backX + (vz - tz) * backZ >= 0.0;
	}

	/** 倒れていて、自分で手当てできる状況か（サーバー側の判定）。 */
	static boolean maySelfTreat(ServerPlayer p) {
		return Rescue.isDowned(p) && Rescue.canOpenOwnPack(p);
	}

	/** 本人のクライアントでも読める版（HUD と E キー用）。 */
	public static boolean canSelfTreat(Player p) {
		return p.getAttachedOrElse(SELF_TREAT, false);
	}

	/**
	 * 倒れた本人が自分のリュックを開く（ソロ・全滅のときだけ）。
	 * 下ろしたまま倒れた場合は、詰まないように背中へ呼び戻してから開く。
	 */
	public static boolean openOwn(ServerPlayer p) {
		if (!maySelfTreat(p)) {
			return false;
		}
		GlobalPos at = p.getAttached(PLACED_AT);
		if (!isWorn(p) && at != null) {
			ServerLevel level = p.level().getServer().getLevel(at.dimension());
			if (level != null) {
				pickUp(p, level, at.pos());
			}
		}
		if (!isWorn(p)) {
			return false;
		}
		return open(p, Component.translatable("container.everest.backpack"), contentsOf(p),
			q -> q == p && isWorn(p) && maySelfTreat(p), colorOf(p));
	}

	/** 仲間の背中のリュックを開く。 */
	public static boolean openWorn(ServerPlayer viewer, ServerPlayer target) {
		if (!canOpenWorn(viewer, target)) {
			return false;
		}
		PackContents contents = contentsOf(target);
		Component title = Component.translatable("container.everest.backpack.other", target.getDisplayName());
		return open(viewer, title, contents,
			p -> !target.isRemoved() && isWorn(target) && p.distanceToSqr(target) <= 36.0, colorOf(target));
	}

	/** 下ろしてあるリュックを開く（誰でも）。 */
	public static boolean openPlaced(ServerPlayer viewer, BlockPos pos) {
		if (!(viewer.level().getBlockEntity(pos) instanceof BackpackBlockEntity be)) {
			return false;
		}
		BlockState st = viewer.level().getBlockState(pos);
		DyeColor color = st.hasProperty(BackpackBlock.COLOR) ? st.getValue(BackpackBlock.COLOR) : DyeColor.RED;
		return open(viewer, Component.translatable("container.everest.backpack"), be.contents(),
			p -> !be.isRemoved() && p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 36.0, color);
	}

	private static boolean open(ServerPlayer viewer, Component title, PackContents contents,
			java.util.function.Predicate<Player> valid, DyeColor color) {
		return viewer.openMenu(new ExtendedMenuProvider<Integer>() {
			@Override
			public Integer getScreenOpeningData(ServerPlayer player) {
				return color.getId();
			}

			@Override
			public Component getDisplayName() {
				return title;
			}

			@Override
			public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
				return new BackpackMenu(containerId, inventory, contents, valid, color.getId());
			}
		}).isPresent();
	}

	/** テスト用: UUID から決まる色の割り当て。 */
	public static DyeColor colorFor(UUID id) {
		return PackColors.pick(java.util.List.of(), id);
	}
}
