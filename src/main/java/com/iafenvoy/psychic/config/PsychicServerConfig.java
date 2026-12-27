package com.iafenvoy.psychic.config;

import com.iafenvoy.jupiter.config.container.AutoInitConfigContainer;
import com.iafenvoy.jupiter.config.entry.BooleanEntry;
import com.iafenvoy.jupiter.config.entry.StringEntry;
import com.iafenvoy.psychic.Psychic;

public final class PsychicServerConfig extends AutoInitConfigContainer {
    public static final PsychicServerConfig INSTANCE = new PsychicServerConfig();
    public final Ai ai = new Ai();
    public final Gameplay gameplay = new Gameplay();

    private PsychicServerConfig() {
        super(Psychic.id("server"), "config.psychic.server", "config/psychic/psychic-server.json");
    }

    public static final class Ai extends AutoInitConfigCategoryBase {
        public final BooleanEntry enabled = BooleanEntry.builder("config.psychic.server.ai.enabled", true).key("enabled").restartRequired().build();
        public final StringEntry endpoint = StringEntry.builder("config.psychic.server.ai.endpoint", "https://api.deepseek.com/chat/completions").key("endpoint").restartRequired().build();
        public final StringEntry model = StringEntry.builder("config.psychic.server.ai.model", "deepseek-chat").key("model").restartRequired().build();
        public final BooleanEntry apiKeyRequired = BooleanEntry.builder("config.psychic.server.ai.api_key_required", true).key("api_key_required").restartRequired().build();
        public final StringEntry outputTokenParameter = StringEntry.builder("config.psychic.server.ai.output_token_parameter", "max_tokens").key("output_token_parameter").restartRequired().build();

        private Ai() {
            super("ai", "config.psychic.server.ai");
        }
    }

    public static final class Gameplay extends AutoInitConfigCategoryBase {
        public final BooleanEntry launchOnToss = BooleanEntry.builder("config.psychic.server.gameplay.launch_on_toss", true).key("launch_on_toss").build();
        public final BooleanEntry anvilAwakening = BooleanEntry.builder("config.psychic.server.gameplay.anvil_awakening", true).key("anvil_awakening").build();

        private Gameplay() {
            super("gameplay", "config.psychic.server.gameplay");
        }
    }
}
