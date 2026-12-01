package com.iafenvoy.psychic.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.core.io.ParsingException;
import com.electronwill.nightconfig.toml.TomlParser;
import com.iafenvoy.jupiter.config.container.AutoInitConfigContainer;
import com.iafenvoy.jupiter.config.entry.BooleanEntry;
import com.iafenvoy.jupiter.config.entry.StringEntry;
import com.iafenvoy.jupiter.config.interfaces.ConfigEntry;
import com.iafenvoy.psychic.Psychic;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class PsychicServerConfig extends AutoInitConfigContainer {
    private static final Path LEGACY_PATH = Path.of("config", "psychic-ai.toml");
    public static final PsychicServerConfig INSTANCE = new PsychicServerConfig();

    public final Ai ai = new Ai();
    public final Gameplay gameplay = new Gameplay();

    private PsychicServerConfig() {
        super(Psychic.id("server"), "config.psychic.server", "config/psychic/psychic-server.json");
    }

    @Override
    public void load() {
        this.ai.getCategory().getConfigs().forEach(ConfigEntry::reset);
        this.gameplay.launchOnToss.reset();
        if (!Files.notExists(Path.of(this.path))) {
            super.load();
            return;
        }
        if (Files.isRegularFile(LEGACY_PATH)) {
            try (BufferedReader reader = Files.newBufferedReader(LEGACY_PATH)) {
                CommentedConfig legacy = new TomlParser().parse(reader);
                importValue(legacy, this.ai.enabled, Boolean.class);
                importValue(legacy, this.ai.endpoint, String.class);
                importValue(legacy, this.ai.model, String.class);
                importValue(legacy, this.ai.apiKeyRequired, Boolean.class);
                importValue(legacy, this.ai.outputTokenParameter, String.class);
            } catch (IOException | ParsingException error) {
                Psychic.LOGGER.warn("Could not import the old Psychic AI configuration from {}", LEGACY_PATH);
                return;
            }
        }
        this.save();
    }

    private static <T> void importValue(UnmodifiableConfig config, ConfigEntry<T> entry, Class<T> type) {
        Object value = config.get(entry.getKey());
        if (type.isInstance(value)) entry.setValue(type.cast(value));
    }

    public static final class Ai extends AutoInitConfigCategoryBase {
        public final BooleanEntry enabled = BooleanEntry.builder("config.psychic.server.ai.enabled", true)
                .key("enabled").restartRequired().build();
        public final StringEntry endpoint = StringEntry.builder("config.psychic.server.ai.endpoint", "https://api.deepseek.com/chat/completions")
                .key("endpoint").restartRequired().build();
        public final StringEntry model = StringEntry.builder("config.psychic.server.ai.model", "deepseek-chat")
                .key("model").restartRequired().build();
        public final BooleanEntry apiKeyRequired = BooleanEntry.builder("config.psychic.server.ai.api_key_required", true)
                .key("api_key_required").restartRequired().build();
        public final StringEntry outputTokenParameter = StringEntry.builder("config.psychic.server.ai.output_token_parameter", "max_tokens")
                .key("output_token_parameter").restartRequired().build();

        private Ai() {
            super("ai", "config.psychic.server.ai");
        }
    }

    public static final class Gameplay extends AutoInitConfigCategoryBase {
        public final BooleanEntry launchOnToss = BooleanEntry.builder("config.psychic.server.gameplay.launch_on_toss", true)
                .key("launch_on_toss").build();

        private Gameplay() {
            super("gameplay", "config.psychic.server.gameplay");
        }
    }
}
