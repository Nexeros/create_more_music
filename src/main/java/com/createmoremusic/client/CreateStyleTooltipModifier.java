package com.createmoremusic.client;

import com.simibubi.create.foundation.item.ItemDescription;
import com.simibubi.create.foundation.item.TooltipHelper;
import com.simibubi.create.foundation.item.TooltipModifier;
import net.createmod.catnip.lang.FontHelper;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import java.util.List;

/**
 * Adds Create-style tooltips: a short one-line summary on normal hover right above
 * Create's "Hold [Shift] for Summary" prompt, expanding into Create's formatted summary
 * and numbered Condition/Behaviour "how to use" blocks when Shift is held.
 */
public class CreateStyleTooltipModifier implements TooltipModifier {

    private final Item item;
    private final ItemDescription.Modifier delegate;

    public CreateStyleTooltipModifier(Item item) {
        this.item = item;
        this.delegate = new ItemDescription.Modifier(item, FontHelper.Palette.STANDARD_CREATE);
    }

    @Override
    public void modify(ItemTooltipEvent event) {
        delegate.modify(event);
        if (!Screen.hasShiftDown()) {
            String shortKey = ItemDescription.getTooltipTranslationKey(item) + ".tooltip.short";
            if (I18n.exists(shortKey)) {
                List<Component> tooltip = event.getToolTip();
                List<Component> shortLines = TooltipHelper.cutStringTextComponent(
                        I18n.get(shortKey),
                        FontHelper.Palette.STANDARD_CREATE
                );
                int insertAt = Math.min(1, tooltip.size());
                tooltip.addAll(insertAt, shortLines);
            }
        }
    }
}
