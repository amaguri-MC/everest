package amaguri.everest.pack.client;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;

/**
 * 背中のリュックのモデル（縦長の登山ザック: 本体・雨蓋・サイドポケット 2 つ・肩ベルト・胸のベルト）。
 * 座標は体（body）の ModelPart と同じ（y 下向き、背中側が +z）。箱の寸法・UV は pack/tools/gen_assets.py の BOXES と同じ。
 * 16 色はテクスチャ（灰色の布×染料の色）を色ごとに持つ。
 */
public final class PackModel extends EntityModel<AvatarRenderState> {
	public static final ModelLayerLocation LAYER = new ModelLayerLocation(Identifier.fromNamespaceAndPath("everest", "backpack"), "main");
	private static final Map<DyeColor, Identifier> TEXTURES = new EnumMap<>(DyeColor.class);

	public PackModel(ModelPart root) {
		super(root);
	}

	public static LayerDefinition createLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		// 体の第2層（z=+2.25、腕は |x|>=3.75、頭の第2層の下端 y=0.5）に入らない位置。数値は gen_assets.py の BOXES と同じ
		root.addOrReplaceChild("main", CubeListBuilder.create().texOffs(0, 0).addBox(-3.0F, 3.0F, 2.4F, 6F, 9F, 4F), PartPose.ZERO);
		root.addOrReplaceChild("lid", CubeListBuilder.create().texOffs(20, 0).addBox(-3.5F, 0.6F, 2.45F, 7F, 3F, 5F), PartPose.ZERO);
		root.addOrReplaceChild("pocket_r", CubeListBuilder.create().texOffs(44, 0).addBox(-3.75F, 7.0F, 2.6F, 1F, 4F, 3F), PartPose.ZERO);
		root.addOrReplaceChild("pocket_l", CubeListBuilder.create().texOffs(52, 0).addBox(2.75F, 7.0F, 2.6F, 1F, 4F, 3F), PartPose.ZERO);
		// 肩ベルト（胸の前。第2層 z=-2.25 の外）と胸のベルト
		root.addOrReplaceChild("strap_r", CubeListBuilder.create().texOffs(0, 14).addBox(-2.0F, 0.5F, -2.8F, 1F, 8.5F, 0.5F), PartPose.ZERO);
		root.addOrReplaceChild("strap_l", CubeListBuilder.create().texOffs(4, 14).addBox(1.0F, 0.5F, -2.8F, 1F, 8.5F, 0.5F), PartPose.ZERO);
		root.addOrReplaceChild("sternum", CubeListBuilder.create().texOffs(8, 14).addBox(-1.0F, 3.0F, -2.75F, 2F, 0.5F, 0.4F), PartPose.ZERO);
		return LayerDefinition.create(mesh, 64, 32);
	}

	/** 色ごとのテクスチャ（ブロックの見た目と同じ PNG を使う）。 */
	public static Identifier texture(DyeColor color) {
		return TEXTURES.computeIfAbsent(color,
			c -> Identifier.fromNamespaceAndPath("everest", "textures/block/backpack_" + c.getSerializedName() + ".png"));
	}
}
