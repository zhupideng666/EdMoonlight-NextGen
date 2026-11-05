"""Mechanical 1.21.11 -> 26.2 renames applied to the whole client tree (idempotent).
Only renames that are unambiguous by receiver/type; everything else is fixed per file."""
import os, re, sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'client', 'java')
MC = r'(\b(?:mc|minecraft|this\.minecraft|Minecraft\.getInstance\(\)|client|this\.mc))'

RULES = [
    # GuiGraphics was renamed (same role: queues GUI render state)
    (r'\bnet\.minecraft\.client\.gui\.GuiGraphics\b(?!Extractor)', 'net.minecraft.client.gui.GuiGraphicsExtractor'),
    (r'\bGuiGraphics\b(?!Extractor)', 'GuiGraphicsExtractor'),
    # Screen management moved to Minecraft.gui (Gui = screens/overlay, Hud = in-game HUD)
    (MC + r'\.setScreen\(', r'\1.gui.setScreen('),
    (MC + r'\.screen\b(?!\s*\()', r'\1.gui.screen()'),
    (MC + r'\.setOverlay\(', r'\1.gui.setOverlay('),
    (MC + r'\.getOverlay\(\)', r'\1.gui.overlay()'),
    # render targets / buffers / camera live on GameRenderer as record-style accessors
    (MC + r'\.getMainRenderTarget\(\)', r'\1.gameRenderer.mainRenderTarget()'),
    (MC + r'\.renderBuffers\(\)', r'\1.gameRenderer.renderBuffers()'),
    (r'\.gameRenderer\.getMainCamera\(\)', '.gameRenderer.mainCamera()'),
    (r'\.gameRenderer\.getLighting\(\)', '.gameRenderer.lighting()'),
    (r'\.gameRenderer\.getFeatureRenderDispatcher\(\)', '.gameRenderer.featureRenderDispatcher()'),
    # singleplayer check
    (MC + r'\.isSingleplayer\(\)', r'\1.hasSingleplayerServer()'),
    # GuiGraphicsExtractor method renames (receiver is a graphics object)
    (r'(\b(?:graphics|g|guiGraphics|gfx|context|ctx|graphics\(\)|RenderContext\.graphics\(\)))\.drawString\(', r'\1.text('),
    (r'(\b(?:graphics|g|guiGraphics|gfx|context|ctx|graphics\(\)|RenderContext\.graphics\(\)))\.drawCenteredString\(', r'\1.centeredText('),
    (r'(\b(?:graphics|g|guiGraphics|gfx|context|ctx|graphics\(\)|RenderContext\.graphics\(\)))\.renderItem\(', r'\1.item('),
    (r'(\b(?:graphics|g|guiGraphics|gfx|context|ctx|graphics\(\)|RenderContext\.graphics\(\)))\.renderFakeItem\(', r'\1.fakeItem('),
    (r'(\b(?:graphics|g|guiGraphics|gfx|context|ctx|graphics\(\)|RenderContext\.graphics\(\)))\.renderItemDecorations\(', r'\1.itemDecorations('),
    (r'(\b(?:graphics|g|guiGraphics|gfx|context|ctx|graphics\(\)|RenderContext\.graphics\(\)))\.renderOutline\(', r'\1.outline('),
    (r'(\b(?:graphics|g|guiGraphics|gfx|context|ctx|graphics\(\)|RenderContext\.graphics\(\)))\.hLine\(', r'\1.horizontalLine('),
    (r'(\b(?:graphics|g|guiGraphics|gfx|context|ctx|graphics\(\)|RenderContext\.graphics\(\)))\.vLine\(', r'\1.verticalLine('),
    # Screen render entry points
    (r'\bpublic void render\(GuiGraphicsExtractor\b', 'public void extractRenderState(GuiGraphicsExtractor'),
    (r'\bsuper\.render\((\w+), (\w+), (\w+), (\w+)\)', r'super.extractRenderState(\1, \2, \3, \4)'),
    (r'\bpublic void renderBackground\(GuiGraphicsExtractor\b', 'public void extractBackground(GuiGraphicsExtractor'),
    (r'\bsuper\.renderBackground\((\w+), (\w+), (\w+), (\w+)\)', r'super.extractBackground(\1, \2, \3, \4)'),
    # inventory click type
    (r'\bnet\.minecraft\.world\.inventory\.ClickType\b', 'net.minecraft.world.inventory.ContainerInput'),
    (r'\bClickType\b', 'ContainerInput'),
]

only = sys.argv[1:]
changed = 0
for dp, _, fns in os.walk(ROOT):
    for fn in fns:
        if not fn.endswith('.java'):
            continue
        p = os.path.join(dp, fn)
        rel = os.path.relpath(p, ROOT).replace('\\', '/')
        if only and not any(rel.startswith(o) for o in only):
            continue
        s = open(p, encoding='utf-8').read()
        t = s
        for a, b in RULES:
            t = re.sub(a, b, t)
        if t != s:
            open(p, 'w', encoding='utf-8', newline='').write(t)
            changed += 1
print('changed', changed, 'files')
