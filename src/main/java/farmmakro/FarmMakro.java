package farmmakro;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

public class FarmMakro implements ClientModInitializer {
    private static final Path CONFIG = FabricLoader.getInstance().getConfigDir().resolve("farmmakro.properties");

    float yaw = 0;
    float pitch = 0;
    int seconds = 20;        // Dauer pro Richtung
    boolean fishing = false;   // Angel-Modus statt Farmen
    int fishSeconds = 20;      // Wartezeit bis zum Einholen
    boolean forward = false; // zusaetzlich W halten

    private boolean openMenu = false;
    private boolean running = false;
    private int ticks = 0;

    @Override
    public void onInitializeClient() {
        load();

        KeyMapping.Category category =
                KeyMapping.Category.register(Identifier.fromNamespaceAndPath("farmmakro", "main"));
        KeyMapping toggle = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.farmmakro.toggle", InputConstants.Type.KEYSYM, InputConstants.KEY_K, category));

        KeyMapping menu = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.farmmakro.menu", InputConstants.Type.KEYSYM, InputConstants.KEY_O, category));

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            while (menu.consumeClick()) openMenu = true;
            // Erst im naechsten Tick oeffnen, sonst schliesst der Chat das Menue wieder
            if (openMenu) {
                openMenu = false;
                stop(client, "Gestoppt");
                client.gui.setScreen(new MenuScreen(this));
            }
            while (toggle.consumeClick()) {
                if (running) stop(client, "Gestoppt");
                else start(client);
            }
            tick(client);
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(literal("farm")
                .executes(c -> { openMenu = true; return 1; })
                .then(literal("start").executes(c -> { start(Minecraft.getInstance()); return 1; }))
                .then(literal("stop").executes(c -> { stop(Minecraft.getInstance(), "Gestoppt"); return 1; }))
                .then(literal("yaw").then(argument("wert", FloatArgumentType.floatArg(-180, 180)).executes(c -> {
                    yaw = FloatArgumentType.getFloat(c, "wert");
                    save();
                    c.getSource().sendFeedback(Component.literal("Yaw = " + yaw));
                    return 1;
                })))
                .then(literal("pitch").then(argument("wert", FloatArgumentType.floatArg(-90, 90)).executes(c -> {
                    pitch = FloatArgumentType.getFloat(c, "wert");
                    save();
                    c.getSource().sendFeedback(Component.literal("Pitch = " + pitch));
                    return 1;
                })))
                .then(literal("zeit").then(argument("sekunden", IntegerArgumentType.integer(1, 600)).executes(c -> {
                    seconds = IntegerArgumentType.getInteger(c, "sekunden");
                    save();
                    c.getSource().sendFeedback(Component.literal("Zeit pro Richtung = " + seconds + " s"));
                    return 1;
                })))
                .then(literal("vorwaerts").then(argument("an", BoolArgumentType.bool()).executes(c -> {
                    forward = BoolArgumentType.getBool(c, "an");
                    save();
                    c.getSource().sendFeedback(Component.literal("Vorwaerts = " + forward));
                    return 1;
                })))
                .then(literal("angeln").then(argument("an", BoolArgumentType.bool()).executes(c -> {
                    fishing = BoolArgumentType.getBool(c, "an");
                    save();
                    c.getSource().sendFeedback(Component.literal("Angel-Modus = " + fishing));
                    return 1;
                })))
                .then(literal("angelzeit").then(argument("sekunden", IntegerArgumentType.integer(1, 120)).executes(c -> {
                    fishSeconds = IntegerArgumentType.getInteger(c, "sekunden");
                    save();
                    c.getSource().sendFeedback(Component.literal("Einholen nach " + fishSeconds + " s"));
                    return 1;
                })))
                .then(literal("info").executes(c -> {
                    c.getSource().sendFeedback(Component.literal("Yaw " + yaw + " | Pitch " + pitch
                            + " | Zeit " + seconds + " s | Vorwaerts " + forward));
                    return 1;
                }))));
    }

    void start(Minecraft client) {
        if (client.player == null) return;
        if (!client.hasSingleplayerServer()) {
            message(client, "Farm Makro funktioniert nur im Einzelspieler.");
            return;
        }
        running = true;
        ticks = 0;
        fishState = 0;
        fishTicks = 0;
        message(client, "Farm Makro gestartet (K zum Stoppen)");
    }

    private void stop(Minecraft client, String reason) {
        if (!running) return;
        running = false;
        client.options.keyAttack.setDown(false);
        client.options.keyUse.setDown(false);
        client.options.keyLeft.setDown(false);
        client.options.keyRight.setDown(false);
        client.options.keyUp.setDown(false);
        message(client, reason);
    }

    private void tick(Minecraft client) {
        if (!running) return;
        LocalPlayer player = client.player;
        if (player == null || !player.isAlive() || !client.hasSingleplayerServer()) {
            stop(client, "Gestoppt");
            return;
        }
        if (client.isPaused()) return;

        player.setYRot(yaw);
        player.setXRot(pitch);

        if (fishing) {
            fishTick(client, player);
            return;
        }

        boolean goLeft = (ticks / (seconds * 20)) % 2 == 0;
        client.options.keyAttack.setDown(true);
        client.options.keyLeft.setDown(goLeft);
        client.options.keyRight.setDown(!goLeft);
        client.options.keyUp.setDown(forward);
        ticks++;
    }

    // Angeln: 0 = auswerfen, 1 = warten auf Biss, 2 = Pause nach dem Einholen
    private int fishState = 0;
    private int fishTicks = 0;

    private void fishTick(Minecraft client, LocalPlayer player) {
        var use = client.options.keyUse;
        use.setDown(false);
        fishTicks++;
        switch (fishState) {
            case 0 -> {
                if (fishTicks > 10) { // kurz warten, dann auswerfen
                    use.setDown(true);
                    fishState = 1;
                    fishTicks = 0;
                }
            }
            case 1 -> {
                var hook = player.fishing;
                boolean lost = hook == null && fishTicks > 20;
                // Biss: die Schnur ruckt nach unten, wenn sie im Wasser liegt
                boolean bite = hook != null && fishTicks > 30 && hook.isInWater()
                        && hook.getDeltaMovement().y < -0.1;
                boolean timeout = fishTicks > fishSeconds * 20;
                if (lost) {
                    fishState = 0;
                    fishTicks = 0;
                } else if (bite || timeout) {
                    use.setDown(true); // einholen
                    fishState = 2;
                    fishTicks = 0;
                }
            }
            default -> {
                if (fishTicks > 25) { // Pause, dann neu auswerfen
                    fishState = 0;
                    fishTicks = 0;
                }
            }
        }
    }

    private void message(Minecraft client, String text) {
        if (client.player != null) client.player.sendSystemMessage(Component.literal(text));
    }

    private void load() {
        if (!Files.exists(CONFIG)) return;
        try (Reader reader = Files.newBufferedReader(CONFIG)) {
            Properties p = new Properties();
            p.load(reader);
            yaw = Float.parseFloat(p.getProperty("yaw", "0"));
            pitch = Float.parseFloat(p.getProperty("pitch", "0"));
            seconds = Math.max(1, Integer.parseInt(p.getProperty("seconds", "20")));
            forward = Boolean.parseBoolean(p.getProperty("forward", "false"));
            fishing = Boolean.parseBoolean(p.getProperty("fishing", "false"));
            fishSeconds = Math.max(1, Integer.parseInt(p.getProperty("fishSeconds", "20")));
        } catch (IOException | NumberFormatException e) {
            System.err.println("Farm Makro: Einstellungen nicht lesbar: " + e);
        }
    }

    void save() {
        Properties p = new Properties();
        p.setProperty("yaw", Float.toString(yaw));
        p.setProperty("pitch", Float.toString(pitch));
        p.setProperty("seconds", Integer.toString(seconds));
        p.setProperty("forward", Boolean.toString(forward));
        p.setProperty("fishing", Boolean.toString(fishing));
        p.setProperty("fishSeconds", Integer.toString(fishSeconds));
        try (Writer writer = Files.newBufferedWriter(CONFIG)) {
            p.store(writer, "Farm Makro");
        } catch (IOException e) {
            System.err.println("Farm Makro: Speichern fehlgeschlagen: " + e);
        }
    }
}
