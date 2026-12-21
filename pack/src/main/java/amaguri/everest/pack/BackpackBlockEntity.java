package amaguri.everest.pack;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** 下ろしたリュックの中身と持ち主。 */
public class BackpackBlockEntity extends BlockEntity {
	private final PackContents contents = new PackContents(this::setChanged);
	private UUID owner;

	public BackpackBlockEntity(BlockPos pos, BlockState state) {
		super(Backpacks.BLOCK_ENTITY, pos, state);
	}

	public PackContents contents() {
		return contents;
	}

	public UUID owner() {
		return owner;
	}

	public void setOwner(UUID owner) {
		this.owner = owner;
		setChanged();
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.store("Pack", PackContents.CODEC, contents);
		if (owner != null) {
			output.store("Owner", UUIDUtil.CODEC, owner);
		}
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		input.read("Pack", PackContents.CODEC).ifPresent(contents::copyFrom);
		input.read("Owner", UUIDUtil.CODEC).ifPresent(u -> owner = u);
	}
}
