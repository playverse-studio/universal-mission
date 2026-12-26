package io.github.playverse.mission.mixin;

import io.github.playverse.mission.type.StatHooks;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {

    @Inject(method = "awardStat", at = @At("TAIL"))
    private void universalMission$onStat(Stat<?> stat, int amount, CallbackInfo ci) {
        StatHooks.onStat((ServerPlayer) (Object) this, stat, amount);
    }
}
