package studio.resourcemix.mixin;

import studio.resourcemix.ResourceMix;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.GameOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Limit the vanilla post-process only while the editor is visible. Do not write the global option. */
@Mixin(GameOptions.class)
abstract class SoftBlur {
    @Inject(method={"method_57703()I","getMenuBackgroundBlurrinessValue()I"},at=@At("HEAD"),cancellable=true,remap=false,require=0)
    private void resourceMix$menuBlur(CallbackInfoReturnable<Integer> result){
        MinecraftClient client=MinecraftClient.getInstance();
        if(client!=null&&ResourceMix.isBrowser(client.currentScreen))result.setReturnValue(2);
    }
}
