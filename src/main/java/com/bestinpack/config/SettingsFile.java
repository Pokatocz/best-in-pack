package com.bestinpack.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** How the settings files are read and written. */
final class SettingsFile {
    private SettingsFile() {}

    private static final Pattern PLACE = Pattern.compile("line (\\d+) column (\\d+)");
    private static final Pattern COMMENT = Pattern.compile("//[^\\n]*|#[^\\n]*|/\\*.*?\\*/", Pattern.DOTALL);
    /** What may stand behind the last bracket: nothing that says anything. */
    private static final Pattern NOTHING = Pattern.compile("[\\s}\\],;]*");

    /**
     * Reads a file the way people write it: comments, trailing commas and unquoted names are fine. Gson stops where the
     * first { } ends. With a bracket that closes too early, everything behind it would be left out without a word – so that
     * is a mistake like a missing comma.
     */
    static JsonObject parse(String text) {
        if (text.startsWith("\ufeff")) text = text.substring(1);
        JsonReader reader = new JsonReader(new StringReader(text));
        reader.setLenient(true);
        JsonElement root = JsonParser.parseReader(reader);
        if (!root.isJsonObject()) throw new IllegalStateException("not a JSON object");
        Matcher place = PLACE.matcher(reader.toString());
        if (place.find()) {
            int line = Integer.parseInt(place.group(1)), from = 0;
            for (int i = 1; i < line; i++) from = text.indexOf('\n', from) + 1;
            String rest = text.substring(Math.min(text.length(), from + Integer.parseInt(place.group(2)) - 1));
            if (!NOTHING.matcher(COMMENT.matcher(rest).replaceAll("")).matches()) {
                throw new IllegalStateException("the } in line " + line + " is too early, more follows after it");
            }
        }
        return root.getAsJsonObject();
    }

    /**
     * Writes a file as a whole: into one beside it, which then takes its place. Neither an editor that reads it at that moment
     * nor a game that is closed in the middle of it leaves half a file behind.
     */
    static void write(Path p, String text) throws IOException {
        if (!Files.isDirectory(p.getParent())) Files.createDirectories(p.getParent());   // which older Java refuses for a link to a folder
        Path file = Files.exists(p) ? p.toRealPath() : p;   // a link to a file somewhere else stays one
        if (Files.exists(file) && !Files.isWritable(file)) throw new IOException("the file is write-protected");   // another could take its place all the same
        Path beside = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.writeString(beside, text);
            try {
                Files.move(beside, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(beside, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(beside);
        }
    }
}
