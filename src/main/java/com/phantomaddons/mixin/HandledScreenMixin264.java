package com.phantomaddons.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import com.phantomaddons.utils.TextUtil;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.misckuudra.ShopKeybinds;
import com.phantomaddons.features.misckuudra.ShopMenu;
import com.phantomaddons.gui.PhantomScreen;
import com.phantomaddons.features.miscskyblock.BlockCloseItem;
import com.phantomaddons.features.miscskyblock.SlotBinds;
import com.phantomaddons.features.loadouts.WardrobeKeybinds;
import com.phantomaddons.features.misckuudra.profile.PartyFinderProfileHook;
import com.phantomaddons.features.misckuudra.profittracker.ChestValueOverlay;
import com.phantomaddons.features.misckuudra.profittracker.CroesusListener;
import com.phantomaddons.features.misckuudra.profittracker.ProfitHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
public class HandledScreenMixin264 {

    private static final int LIME_GREEN_HIGHLIGHT = 0x6632CD32;

    @Shadow protected int leftPos;
    @Shadow protected int topPos;
    @Final @Shadow protected int imageWidth;

    @Shadow protected SlotWidget getHoveredSlot() { return null; }
    @Shadow protected void slotClicked(SlotWidget widget, int slotId, int mouseButton, ContainerInput type) {}

    private Slot kuudrahelper$hoveredSlot() {
        SlotWidget widget = getHoveredSlot();
        return widget == null ? null : widget.slot();
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("HEAD"), cancellable = true)
    private void kuudrahelper$shopMenuRender(GuiGraphicsExtractor ctx, CallbackInfo ci) {
        int mx = ctx.mouseX(), my = ctx.mouseY();
        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        ShopMenu.Layout layout = ShopMenu.layout(self);
        if (layout == null) return;

        ShopMenu.Entry hovered = ShopMenu.render(ctx, self, layout, mx, my);
        if (hovered != null && !hovered.stack().isEmpty()) {
            ctx.setTooltipForNextFrame(Minecraft.getInstance().font, hovered.stack(), mx, my);
        }
        ci.cancel();
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void kuudrahelper$shopMenuClick(MouseButtonEvent event, boolean isDoubleClick,
                                            CallbackInfoReturnable<Boolean> cir) {
        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        ShopMenu.Layout layout = ShopMenu.layout(self);
        if (layout == null) return;

        int button = event.button();
        int code = PhantomScreen.MOUSE_OFFSET + button;
        if (PhantomConfig.isShopKeybindsEnabled()
                && (code == PhantomConfig.getShopMainKey() || code == PhantomConfig.getShopCannonKey())) return;

        ShopMenu.Entry hit = layout.at(event.x(), event.y());
        int press = button == InputConstants.MOUSE_BUTTON_LEFT ? 0
                : button == InputConstants.MOUSE_BUTTON_RIGHT ? 1
                : button == InputConstants.MOUSE_BUTTON_MIDDLE ? 2 : -1;
        if (hit != null && hit.clickable() && press >= 0) {
            ContainerInput type = press == 2 ? ContainerInput.CLONE
                    : com.phantomaddons.utils.InputCompat.isShiftDown() ? ContainerInput.QUICK_MOVE : ContainerInput.PICKUP;
            slotClicked(null, hit.slotIndex(), press, type);
        }
        cir.setReturnValue(true);
    }

    @Inject(method = "mouseReleased", at = @At("HEAD"), cancellable = true, require = 0)
    private void kuudrahelper$shopMenuRelease(MouseButtonEvent event, CallbackInfoReturnable<Boolean> cir) {
        WardrobeKeybinds.onMouseReleased(event.button());
        if (ShopMenu.layout((AbstractContainerScreen<?>) (Object) this) != null) cir.setReturnValue(true);
    }

    private int kuudrahelper$getMenuSlotId(AbstractContainerScreen<?> screen, Slot slot) {
        return slot == null ? -1 : screen.getMenu().slots.indexOf(slot);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void kuudrahelper$containerKeys(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null) return;

        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        int key = event.key();

        if (self instanceof InventoryScreen && SlotBinds.handleKeyPress(self, key, kuudrahelper$hoveredSlot())) {
            cir.setReturnValue(true);
            return;
        }
        if (WardrobeKeybinds.handleKey(self, key, mc)) {
            cir.setReturnValue(true);
            return;
        }
        if (ShopKeybinds.handleKey(self, key, mc)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void kuudrahelper$containerMouse(MouseButtonEvent event, boolean isDoubleClick,
                                             CallbackInfoReturnable<Boolean> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null) return;

        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        int button = event.button();

        if (WardrobeKeybinds.handleMouseButton(self, button, mc)) {
            cir.setReturnValue(true);
            return;
        }
        if (ShopKeybinds.handleMouseButton(self, button, mc)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void kuudrahelper$profitButtonClick(MouseButtonEvent event, boolean isDouble,
                                                CallbackInfoReturnable<Boolean> cir) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return;
        if (!ProfitHud.shouldShow()) return;
        int mx = (int) event.x(), my = (int) event.y();
        if (ProfitHud.handleClick(mx, my)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "slotClicked(Lnet/minecraft/client/gui/components/inventory/SlotWidget;IILnet/minecraft/world/inventory/ContainerInput;)V", at = @At("HEAD"), cancellable = true)
    private void kuudrahelper$middleClickShopGui(SlotWidget widget, int slotId, int mouseButton,
                                                 ContainerInput clickType, CallbackInfo ci) {
        Slot slot = widget == null ? null : widget.slot();
        if (!PhantomConfig.isMiddleClickShopGuiEnabled()) return;
        if (mouseButton != 0 || clickType != ContainerInput.PICKUP) return;
        if (slot == null || slot.getItem().isEmpty()) return;

        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        String title = TextUtil.stripColor(self.getTitle().getString());
        if (!title.contains("Perk Menu")) return;

        ci.cancel();
        this.slotClicked(widget, slotId, 2, ContainerInput.CLONE);
    }

    @Inject(method = "slotClicked(Lnet/minecraft/client/gui/components/inventory/SlotWidget;IILnet/minecraft/world/inventory/ContainerInput;)V", at = @At("HEAD"), cancellable = true)
    private void kuudrahelper$blockCloseItemClick(SlotWidget widget, int slotId, int mouseButton,
                                                  ContainerInput clickType, CallbackInfo ci) {
        Slot slot = widget == null ? null : widget.slot();
        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        if (!(self instanceof InventoryScreen) && BlockCloseItem.shouldBlock(slot)) {
            ci.cancel();
        }
    }

    @Inject(method = "slotClicked(Lnet/minecraft/client/gui/components/inventory/SlotWidget;IILnet/minecraft/world/inventory/ContainerInput;)V", at = @At("HEAD"), cancellable = true)
    private void kuudrahelper$slotBindsClick(SlotWidget widget, int slotId, int mouseButton,
                                             ContainerInput clickType, CallbackInfo ci) {
        Slot slot = widget == null ? null : widget.slot();
        if (slot != null) slotId = slot.index;
        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        boolean isKuudraChest = PhantomConfig.isProfitTrackerEnabled()
                && kuudrahelper$kind(self) == KIND_KUUDRA_CHEST;

        if (isKuudraChest && PhantomConfig.isBlockExpensiveRerollEnabled()
                && kuudrahelper$cachedAnalysis != null
                && slotId == kuudrahelper$cachedAnalysis.rerollSlotIndex()
                && !isControlDown()
                && CroesusListener.hasExpensiveRerollBlockItem(self)) {
            ci.cancel();
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                        "§cBlocked Reroll - Expensive Item Detected - Hold CTRL to override"));
            }
            return;
        }

        if (isKuudraChest) {
            kuudrahelper$cachedAnalysis = null;
        }

        if (clickType != ContainerInput.QUICK_MOVE) return;
        if (self instanceof InventoryScreen && SlotBinds.handleShiftClick(self, slot)) {
            ci.cancel();
        }
    }

    @Inject(method = "removed", at = @At("HEAD"))
    private void kuudrahelper$onRemoved(CallbackInfo ci) {
        SlotBinds.clearPending();
        kuudrahelper$cachedAnalysis = null;
        kuudrahelper$lastChestSignature = 0;
        kuudrahelper$screenKind = KIND_UNRESOLVED;
        ChestValueOverlay.reset();
        PartyFinderProfileHook.reset();
    }

    // ── Croesus + Profit Tracker ──────────────────────────────────────────────────

    private CroesusListener.ChestAnalysis kuudrahelper$cachedAnalysis = null;

    private static final int KIND_UNRESOLVED = -1, KIND_OTHER = 0,
                             KIND_CROESUS = 1, KIND_KUUDRA_CHEST = 2, KIND_PARTY_FINDER = 3;
    private int kuudrahelper$screenKind = KIND_UNRESOLVED;

    private int kuudrahelper$kind(AbstractContainerScreen<?> self) {
        if (kuudrahelper$screenKind == KIND_UNRESOLVED) {
            if (CroesusListener.isCroesusMain(self)) {
                kuudrahelper$screenKind = KIND_CROESUS;
            } else if (CroesusListener.isKuudraChest(self)) {
                kuudrahelper$screenKind = KIND_KUUDRA_CHEST;
            } else if (TextUtil.stripColor(self.getTitle().getString())
                    .equalsIgnoreCase("Party Finder")) {
                kuudrahelper$screenKind = KIND_PARTY_FINDER;
            } else {
                kuudrahelper$screenKind = KIND_OTHER;
            }
        }
        return kuudrahelper$screenKind;
    }

    private int kuudrahelper$lastChestSignature = 0;

    private static int kuudrahelper$chestSignature(AbstractContainerScreen<?> self) {
        var slots = self.getMenu().slots;
        int chestSlots = Math.max(0, slots.size() - 36);
        int h = 1;
        for (int i = 0; i < chestSlots; i++) {
            ItemStack stack = slots.get(i).getItem();
            h = 31 * h + (stack.isEmpty() ? 0 : System.identityHashCode(stack) * 31 + stack.getCount());
        }
        return h;
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("HEAD"))
    private void kuudrahelper$inventoryOverlay(GuiGraphicsExtractor ctx, CallbackInfo ci) {
        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        boolean profitOn = PhantomConfig.isProfitTrackerEnabled();
        int kind = kuudrahelper$kind(self);

        if (kind == KIND_PARTY_FINDER) {
            PartyFinderProfileHook.checkShiftHover(self, kuudrahelper$hoveredSlot(), Minecraft.getInstance());
        }

        // ── Croesus main menu: highlight unopened chests ──────────────────────────
        if (PhantomConfig.isHighlightUnopenedChestsEnabled() && kind == KIND_CROESUS) {
            ctx.nextStratum();
            AbstractContainerMenu menu = self.getMenu();
            for (Slot slot : menu.slots) {
                ItemStack stack = slot.getItem();
                if (CroesusListener.isUnopenedChest(stack)) {
                    int sx = leftPos + slot.x - 1;
                    int sy = topPos  + slot.y - 1;
                    ctx.fill(sx, sy, sx + 18, sy + 18, 0x6600FFFF); // aqua highlight
                }
            }
            return;
        }

        // ── Kuudra reward chest: value overlay + highlight reroll/wheel slots ─────
        if (profitOn && kind == KIND_KUUDRA_CHEST) {
            if (!ChestValueOverlay.isChestOpen()) {
                ChestValueOverlay.onChestOpen(self);
            }
            int signature = 31 * kuudrahelper$chestSignature(self) + PhantomConfig.getKuudraPriceMode().ordinal();
            if (signature != kuudrahelper$lastChestSignature || kuudrahelper$cachedAnalysis == null) {
                if (ChestValueOverlay.areSlotsReady(self)) {
                    kuudrahelper$lastChestSignature = signature;
                    kuudrahelper$cachedAnalysis = CroesusListener.analyseChest(self);
                    ChestValueOverlay.updatePending(kuudrahelper$cachedAnalysis);
                }
            }
            CroesusListener.ChestAnalysis a = kuudrahelper$cachedAnalysis;
            AbstractContainerMenu menu = self.getMenu();
            ctx.nextStratum();

            ChestValueOverlay.render(ctx, a);

            if (a != null && PhantomConfig.isProfitRerollCalc()) {
                if (a.rerollProfit() && a.rerollSlotIndex() >= 0 && a.rerollSlotIndex() < menu.slots.size()) {
                    Slot rs = menu.slots.get(a.rerollSlotIndex());
                    ctx.fill(leftPos + rs.x - 1, topPos + rs.y - 1,
                             leftPos + rs.x + 17, topPos + rs.y + 17, LIME_GREEN_HIGHLIGHT);
                }
                if (a.wheelOfFate() && a.wheelSlotIndex() >= 0 && a.wheelSlotIndex() < menu.slots.size()) {
                    Slot ws = menu.slots.get(a.wheelSlotIndex());
                    ctx.fill(leftPos + ws.x - 1, topPos + ws.y - 1,
                             leftPos + ws.x + 17, topPos + ws.y + 17, LIME_GREEN_HIGHLIGHT);
                }
            }
            return;
        }
    }

    private static boolean isControlDown() {
        return com.phantomaddons.utils.InputCompat.isCtrlDown();
    }

}
