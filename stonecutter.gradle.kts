plugins {
    id("dev.kikugie.stonecutter")
}

stonecutter active "26.2.x"

stonecutter parameters {
    if (current.parsed >= "26.3") replacements {
        string(true) {
            replace(".mulPose(", ".rotate(")
            replace("EnderMan", "Enderman")
            replace("com.mojang.blaze3d.pipeline.DepthStencilState", "com.mojang.renderpearl.api.pipeline.DepthStencilState")
            replace("com.mojang.blaze3d.pipeline.ColorTargetState", "com.mojang.renderpearl.api.pipeline.ColorTargetState")
            replace("com.mojang.blaze3d.platform.CompareOp", "com.mojang.renderpearl.api.pipeline.CompareOp")
        }
    }

    // RenderPipeline lived in renderpearl for 26.3 only; 26.4 moved it back to blaze3d.
    if (current.parsed >= "26.3" && current.parsed < "26.4") replacements {
        string(true) {
            replace("com.mojang.blaze3d.pipeline.RenderPipeline", "com.mojang.renderpearl.api.pipeline.RenderPipeline")
        }
    }

    if (current.parsed >= "26.4") replacements {
        string(true) {
            replace("import net.minecraft.client.renderer.RenderPipelines;", "import net.minecraft.client.gui.GuiPipeline;")
            replace("RenderPipelines.GUI_TEXTURED", "GuiPipeline.TEXTURED")
            replace("net.minecraft.commands.SharedSuggestionProvider", "net.minecraft.commands.suggestions.SuggestionContext")
            replace("SharedSuggestionProvider", "SuggestionContext")
            replace("Mth.clamp(", "Math.clamp(")
            replace("lines.add(strip(line.getString()).trim())", "lines.add(strip(line.getString(Integer.MAX_VALUE)).trim())")
            replace("out.add(TextUtil.stripColor(line.getString()).strip())", "out.add(TextUtil.stripColor(line.getString(Integer.MAX_VALUE)).strip())")
            replace("SimpleSoundInstance.forUI(ev, pitch, volume)", "SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(ev), pitch, volume)")
            // 26.4 merged flowing/still lava into the single Fluids.LAVA
            replace("state.getType() == Fluids.LAVA || state.getType() == Fluids.FLOWING_LAVA", "state.getType() == Fluids.LAVA")
            replace("state.getType().isSame(Fluids.LAVA)", "state.getType() == Fluids.LAVA")
            replace("Fluids.LAVA, Fluids.FLOWING_LAVA,", "Fluids.LAVA,")
        }
    }

    // 26.4: screens and HUD elements no longer receive mouse position / tick delta as parameters;
    // they are read from the GuiGraphicsExtractor instead.
    if (current.parsed >= "26.4") replacements {
        // Only the forward direction is ever used here, so the reverse pattern never matches.
        val never = "(?!)"
        regex(true) {
            // Screen overrides: keep the body, but read the old parameters from the extractor.
            replace("""(extractRenderState|extractBackground)\(GuiGraphicsExtractor (\w+), int (\w+), int (\w+), float (\w+)\) \{""",
                    "$1(GuiGraphicsExtractor $2) { int $3 = $2.mouseX(); int $4 = $2.mouseY(); float $5 = $2.partialTicks();", never, "")
            replace("""super\.(extractRenderState|extractBackground)\((\w+), \w+, \w+, \w+\)""", "super.$1($2)", never, "")
            replace("""(?<![\w.])(extractBackground)\((\w+), \w+, \w+, \w+\);""", "$1($2);", never, "")
            // HUD elements: (ctx, tickDelta) -> ... and (ctx, DeltaTracker) method references
            replace("""(Identifier\.fromNamespaceAndPath\("phantomaddons", "\w+"\),\s*)\((\w+), \w+\) ->""", "$1($2) ->", never, "")
            replace("""\(GuiGraphicsExtractor (\w+), DeltaTracker \w+\)""", "(GuiGraphicsExtractor $1)", never, "")
            // Mixin handlers for the same methods
            replace("""GuiGraphicsExtractor (\w+), int \w+, int \w+,\s*float \w+,\s*CallbackInfo""", "GuiGraphicsExtractor $1, CallbackInfo", never, "")
            replace("""GuiGraphicsExtractor (\w+), DeltaTracker \w+, CallbackInfo""", "GuiGraphicsExtractor $1, CallbackInfo", never, "")
            // FormattedText: the styled visit is now visitUnbounded
            replace("""\.visit\(\(((?:Style )?\w+), ((?:String )?\w+)\) -> \{""", ".visitUnbounded(($1, $2) -> {", never, "")
        }
    }

    if (current.parsed < "26.2") replacements {
        string(true) {
            replace("net.minecraft.world.entity.monster.cubemob.Slime", "net.minecraft.world.entity.monster.Slime")
            replace("AbstractCubeMob", "Slime")
            replace(".gui.screen()", ".screen")
            replace(".gui.setScreen(", ".setScreen(")
            replace("mc.gui.hud.isHidden()", "mc.options.hideGui")
            replace("\"submitArmWithItem\"", "\"renderArmWithItem\"")
        }
    }
}
