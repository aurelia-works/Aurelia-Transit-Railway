package org.mtr.atr.mixin;

import org.mtr.core.data.NameColorDataBase;
import org.mtr.mod.screen.EditNameColorScreenBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The station, route or depot an MTR editor was opened for. */
@Mixin(value = EditNameColorScreenBase.class, remap = false)
public interface EditNameColorScreenBaseAccessor {

	@Accessor("data")
	NameColorDataBase atr$data();
}
