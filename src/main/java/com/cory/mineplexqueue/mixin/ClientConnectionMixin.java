package com.cory.mineplexqueue.mixin;

import com.cory.mineplexqueue.PacketAudit;
import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.packet.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientConnection.class)
abstract class ClientConnectionMixin {
    @Inject(method = "send(Lnet/minecraft/network/packet/Packet;Lio/netty/channel/ChannelFutureListener;Z)V", at = @At("HEAD"))
    private void mineplexqueue$auditOutgoing(Packet<?> packet, ChannelFutureListener callbacks, boolean flush, CallbackInfo ci) {
        PacketAudit.logOutgoing(packet);
    }
}
