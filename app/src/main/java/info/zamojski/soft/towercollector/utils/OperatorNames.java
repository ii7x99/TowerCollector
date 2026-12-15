/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.utils;

import java.util.HashMap;
import java.util.Map;

/**
 * Friendly names for a few common operators (Oman, plus those seen in testing). Unknown
 * operators fall back to their "MCC-MNC" code, so nothing is ever hidden.
 */
public final class OperatorNames {

    private static final Map<String, String> NAMES = new HashMap<>();

    static {
        // Oman
        NAMES.put("422-2", "Omantel");
        NAMES.put("422-3", "Ooredoo");
        NAMES.put("422-4", "Omantel");
        NAMES.put("422-50", "Vodafone");
        // Italy (seen in sample exports)
        NAMES.put("222-1", "TIM");
        NAMES.put("222-10", "Vodafone IT");
        NAMES.put("222-88", "WindTre");
        NAMES.put("222-99", "WindTre");
        NAMES.put("222-50", "Iliad");
    }

    private OperatorNames() {
    }

    /**
     * @param code "MCC-MNC"
     * @return a friendly name with the code, or just the code when unknown
     */
    public static String friendly(String code) {
        String name = NAMES.get(code);
        return name != null ? name + " (" + code + ")" : code;
    }
}
