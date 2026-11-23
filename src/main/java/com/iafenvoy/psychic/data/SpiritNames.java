package com.iafenvoy.psychic.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The first name is displayed in replies. All names can be used to address the spirit.
 */
public record SpiritNames(List<String> names) {
    private static final Codec<String> NAME_CODEC = Codec.string(1, 32)
            .validate(name -> isValid(name) ? DataResult.success(name) : DataResult.error(() -> "Invalid spirit name"));
    public static final Codec<SpiritNames> LIST_CODEC = NAME_CODEC.listOf().xmap(SpiritNames::new, SpiritNames::names);
    public static final MapCodec<SpiritNames> MAP_CODEC = LIST_CODEC.fieldOf("names");
    public static final SpiritNames EMPTY = new SpiritNames(List.of());

    public SpiritNames {
        ArrayList<String> unique = new ArrayList<>();
        for (String name : names) {
            if (!isValid(name)) throw new IllegalArgumentException("Invalid spirit name");
            if (unique.stream().noneMatch(name::equalsIgnoreCase)) unique.add(name);
        }
        names = List.copyOf(unique);
    }

    public static boolean isValid(String name) {
        return !name.isBlank() && name.length() <= 32 && name.chars().noneMatch(Character::isISOControl);
    }

    public Optional<String> primary() {
        return this.names.isEmpty() ? Optional.empty() : Optional.of(this.names.getFirst());
    }

    public List<String> aliases() {
        return this.names.isEmpty() ? List.of() : this.names.subList(1, this.names.size());
    }

    public boolean matches(String name) {
        return this.names.stream().anyMatch(name::equalsIgnoreCase);
    }

    public int matchingPrefixLength(String text) {
        int longest = 0;
        for (String name : this.names) {
            longest = Math.max(longest, matchingPrefixLength(text, name));
        }
        return longest;
    }

    public static int matchingPrefixLength(String text, String name) {
        int length = name.length();
        return length > 0 && length < text.length() && text.charAt(length) == ' '
                && text.regionMatches(true, 0, name, 0, length) ? length : 0;
    }

    public SpiritNames withPrimary(String name) {
        ArrayList<String> updated = new ArrayList<>();
        updated.add(name);
        updated.addAll(this.aliases());
        return new SpiritNames(updated);
    }

    public SpiritNames withAlias(String name) {
        if (this.names.isEmpty()) throw new IllegalStateException("Set a primary name before adding aliases");
        ArrayList<String> updated = new ArrayList<>(this.names);
        updated.add(name);
        return new SpiritNames(updated);
    }

    public SpiritNames withoutAlias(String name) {
        ArrayList<String> updated = new ArrayList<>();
        this.primary().ifPresent(updated::add);
        this.aliases().stream().filter(alias -> !alias.equalsIgnoreCase(name)).forEach(updated::add);
        return new SpiritNames(updated);
    }
}
