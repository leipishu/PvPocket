package com.leipishu.pvpocket.client.compat;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;

/**
 * Key bindings, whose category argument and match check both changed in 1.21.11.
 *
 * <p>The category is a translation key string before 1.21.11 and a registered object after it,
 * whose label comes from {@code key.category.<namespace>.<path>}. Bindings are built through
 * {@link #key} so the call sites name neither shape.
 */
public final class PvKeys {

    /** The id of the "PvPocket" heading on the controls page. */
    private static final String CATEGORY_ID = "pvpocket:main";


    private PvKeys() {
    }

    /** A key binding in the mod's own category. */
    public static KeyMapping key(String name, int defaultKey) {
        return new KeyMapping(name, InputConstants.Type.KEYSYM, defaultKey,
                "key.categories.pvpocket");
    }

    /** Whether a key press is the one this binding holds. */
    public static boolean matches(KeyMapping mapping, int keyCode, int scanCode) {
        return mapping.matches(keyCode, scanCode);
    }

    /** The key value for a keyboard code, as {@code KeyMapping.setKey} wants it. */
    public static InputConstants.Key keyOf(int keyCode, int scanCode) {
        return InputConstants.getKey(keyCode, scanCode);
    }

}
