package farmmakro;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** Einstellungsmenue: Kategorien links, Optionen rechts. */
public class MenuScreen extends Screen {
    private static final int W = 320, H = 180;
    private static final int BACKGROUND = 0xF0151820, SIDEBAR = 0xFF1D212B, CARD = 0xFF252A36;
    private static final int ACCENT = 0xFF4FD1A5, WHITE = 0xFFFFFFFF, GRAY = 0xFF9AA3B2;
    private static final String[] TABS = {"Blick", "Bewegung", "Angeln"};

    private final FarmMakro mod;
    private int tab = 0;
    private int left, top;

    MenuScreen(FarmMakro mod) {
        super(Component.literal("Farm Makro"));
        this.mod = mod;
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;

        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            button((tab == i ? "§a> " : "") + TABS[i], left + 8, top + 30 + i * 24, 74, () -> {
                tab = index;
                rebuildWidgets();
            });
        }

        if (tab == 0) {
            field(0, Float.toString(mod.yaw), v -> mod.yaw = clamp(v, 180));
            field(1, Float.toString(mod.pitch), v -> mod.pitch = clamp(v, 90));
            button("Aktuellen Blick übernehmen", left + 100, top + 112, 208, () -> {
                if (minecraft.player == null) return;
                // auf eine Nachkommastelle runden, Yaw auf -180 bis 180 bringen
                float y = ((minecraft.player.getYRot() % 360) + 540) % 360 - 180;
                mod.yaw = Math.round(y * 10) / 10f;
                mod.pitch = Math.round(minecraft.player.getXRot() * 10) / 10f;
                mod.save();
                rebuildWidgets();
            });
        } else if (tab == 2) {
            field(0, Integer.toString(mod.fishSeconds), v -> mod.fishSeconds = (int) Math.max(1, Math.min(120, v)));
            button(mod.fishing ? "§aAN" : "§cAUS", left + 230, top + 70, 70, () -> {
                mod.fishing = !mod.fishing;
                mod.save();
                rebuildWidgets();
            });
        } else {
            field(0, Integer.toString(mod.seconds), v -> mod.seconds = (int) Math.max(1, Math.min(600, v)));
            button(mod.forward ? "§aAN" : "§cAUS", left + 230, top + 70, 70, () -> {
                mod.forward = !mod.forward;
                mod.save();
                rebuildWidgets();
            });
        }

        button("§aStarten", left + 100, top + H - 28, 100, () -> {
            minecraft.gui.setScreen(null);
            mod.start(minecraft);
        });
        button("Schließen", left + 208, top + H - 28, 100, () -> minecraft.gui.setScreen(null));
    }

    private void button(String label, int x, int y, int w, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> action.run())
                .bounds(x, y, w, 20).build());
    }

    private void field(int row, String value, Consumer<Float> apply) {
        EditBox box = new EditBox(font, left + 230, top + 36 + row * 34, 70, 20, Component.literal("Wert"));
        box.setValue(value);
        box.setResponder(text -> {
            try {
                float number = Float.parseFloat(text.replace(',', '.'));
                if (!Float.isFinite(number)) return;
                apply.accept(number);
                mod.save();
            } catch (NumberFormatException ignored) {
                // unfertige Eingabe wie "-" einfach ignorieren
            }
        });
        addRenderableWidget(box);
    }

    private static float clamp(float value, float limit) {
        return Math.max(-limit, Math.min(limit, value));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        g.fill(left, top, left + W, top + H, BACKGROUND);
        g.fill(left, top, left + 90, top + H, SIDEBAR);
        g.fill(left, top, left + W, top + 2, ACCENT);
        g.text(font, "Farm Makro", left + 10, top + 12, ACCENT);
        g.text(font, TABS[tab], left + 100, top + 12, WHITE);

        String[] labels = tab == 0
                ? new String[]{"Yaw (-180 bis 180)", "Pitch (-90 bis 90)"}
                : tab == 2
                ? new String[]{"Max. Wartezeit (Sekunden)", "Angel-Modus (statt Farmen)"}
                : new String[]{"Sekunden pro Richtung", "Vorwärts (W) halten"};
        for (int i = 0; i < labels.length; i++) {
            int y = top + 30 + i * 34;
            g.fill(left + 98, y, left + W - 8, y + 32, CARD);
            g.text(font, labels[i], left + 104, y + 12, GRAY);
        }
        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
