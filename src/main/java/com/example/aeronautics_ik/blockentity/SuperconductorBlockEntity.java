package com.example.aeronautics_ik.blockentity;

import com.example.aeronautics_ik.client.SuperconductorField;
import com.example.aeronautics_ik.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Superconductor block entity: only a marker, so the client knows where Superconductors are without scanning chunks.
 *
 * <p>It does nothing per tick on either side, sends nothing and draws nothing. Superconductors are built to be stacked
 * by the thousand, so all per-block work is gone:
 * <ul>
 *   <li>levitation is Sable's floating-material system ({@code data/aeronautics_ik/floating_materials} and
 *       {@code physics_block_properties}), not this class;</li>
 *   <li>the look is an ordinary block model in the chunk mesh, its glow animated by the texture;</li>
 *   <li>arcs and hum come from {@link SuperconductorField}, which this entity registers with on the client and
 *       which keeps a fixed budget however many Superconductors there are.</li>
 * </ul>
 */
public class SuperconductorBlockEntity extends BlockEntity {

    public SuperconductorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SUPERCONDUCTOR.get(), pos, state);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide) SuperconductorField.add(worldPosition);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && level.isClientSide) SuperconductorField.remove(worldPosition);
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level != null && level.isClientSide) SuperconductorField.remove(worldPosition);
    }
}
