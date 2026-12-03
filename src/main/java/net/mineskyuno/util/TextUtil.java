package net.mineskyuno.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;

public final class TextUtil {

    public static final String PRIMARY = "#38BDF8";
    public static final String SUCCESS = "#22C55E";
    public static final String ERROR = "#EF4444";
    public static final String WARNING = "#FACC15";
    public static final String NEUTRAL = "#FFFFFF";
    public static final String MUTED = "#A1A1AA";
    public static final String DARK = "#52525B";
    public static final String PREFIX_RAW = "<#" + PRIMARY + ">ᴜɴᴏ <#" + DARK + ">» <#" + MUTED + ">";

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private static final Map<Character, Character> SMALL_CAPS = new HashMap<>();

    static {
        String normal = "abcdefghijklmnopqrstuvwxyz";
        String small = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ";
        for (int i = 0; i < normal.length(); i++) {
            SMALL_CAPS.put(normal.charAt(i), small.charAt(i));
            SMALL_CAPS.put(Character.toUpperCase(normal.charAt(i)), small.charAt(i));
        }
    }

    private TextUtil() {}

    public static @NotNull String toSmallCaps(@NotNull String input) {
        StringBuilder sb = new StringBuilder(input.length());
        for (char c : input.toCharArray()) {
            if (SMALL_CAPS.containsKey(c)) {
                sb.append(SMALL_CAPS.get(c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    public static @NotNull Component parse(@NotNull String miniMessage) {
        String withPrefix = miniMessage.replace("<prefix>", PREFIX_RAW);
        return MINI.deserialize(withPrefix);
    }

    public static void send(@NotNull CommandSender sender, @NotNull String miniMessage) {
        sender.sendMessage(parse(miniMessage));
    }

    public static void actionBar(@NotNull Player player, @NotNull String miniMessage) {
        player.sendActionBar(parse(miniMessage));
    }

    public static @NotNull String colorTag(@NotNull net.mineskyuno.model.CardColor color) {
        return switch (color) {
            case RED -> "<#" + ERROR + ">";
            case BLUE -> "<#" + PRIMARY + ">";
            case GREEN -> "<#" + SUCCESS + ">";
            case YELLOW -> "<#" + WARNING + ">";
            case WILD -> "<#" + NEUTRAL + ">";
        };
    }

    public static @NotNull String cardDisplayName(@NotNull net.mineskyuno.model.Card card) {
        net.mineskyuno.model.CardColor displayColor = card.effectiveColor();
        String tag = colorTag(displayColor);
        String name = toSmallCaps(card.getType().getKey());
        if (card.getType().isNumber()) {
            name = String.valueOf(card.getType().getNumericValue());
        }
        return tag + toSmallCaps(displayColor.displayKey()) + " <#" + DARK + ">• " + tag + name;
    }

    public static @NotNull String replacePlaceholders(@NotNull String template, @NotNull Map<String, String> placeholders) {
        String result = template;
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            result = result.replace("<" + entry.getKey() + ">", entry.getValue());
        }
        return result;
    }
}