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
 * 背中のリュックのモデル（登山ザック: 本体・雨蓋・サイドポケット 2 つ・銀マット）。
 * 座標は体（body）の ModelPart と同じ。背面は z=+2。箱の寸法・UV は pack/tools/gen_assets.py の BOXES と同じ。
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
		float z = 2.05F;
		root.addOrReplaceChild("main", CubeListBuilder.create().texOffs(0, 0).addBox(-3.0F, 1.0F, z, 6.0F, 9.0F, 4.0F), PartPose.ZERO);
		root.addOrReplaceChild("lid", CubeListBuilder.create().texOffs(22, 0).addBox(-3.5F, -1.0F, z, 7.0F, 3.0F, 5.0F), PartPose.ZERO);
		root.addOrReplaceChild("pocket_r", CubeListBuilder.create().texOffs(46, 0).addBox(-5.0F, 4.0F, z, 2.0F, 5.0F, 3.0F), PartPose.ZERO);
		root.addOrReplaceChild("pocket_l", CubeListBuilder.create().texOffs(0, 14).addBox(3.0F, 4.0F, z, 2.0F, 5.0F, 3.0F), PartPose.ZERO);
		root.addOrReplaceChild("roll", CubeListBuilder.create().texOffs(12, 14).addBox(-3.5F, 10.0F, z, 7.0F, 2.0F, 3.0F), PartPose.ZERO);
		return LayerDefinition.create(mesh, 64, 32);
	}

	/** 色ごとのテクスチャ（ブロックの見た目と同じ PNG を使う）。 */
	public static Identifier texture(DyeColor color) {
		return TEXTURES.computeIfAbsent(color,
			c -> Identifier.fromNamespaceAndPath("everest", "textures/block/backpack_" + c.getSerializedName() + ".png"));
	}
}
