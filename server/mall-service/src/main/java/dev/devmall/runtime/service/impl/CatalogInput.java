package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.service.CatalogDraftService;
import java.text.Normalizer;

final class CatalogInput {
    private CatalogInput() {}

    static String text(String raw, int max, boolean optional) {
        if (raw == null || raw.codePoints().anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.SURROGATE)) {
            throw Fault.bad("INVALID_INPUT");
        }
        String clean = Normalizer.normalize(raw, Normalizer.Form.NFC).strip();
        if (clean.length() > max || (!optional && clean.codePoints().allMatch(c -> Character.isWhitespace(c)
                || Character.isSpaceChar(c) || Character.getType(c) == Character.FORMAT))) {
            throw Fault.bad("INVALID_INPUT");
        }
        return clean;
    }

    static void validatePrices(long saleCents, long listCents) {
        if (saleCents < 1 || listCents < saleCents || listCents > CatalogDraftService.MAX_CENTS) {
            throw Fault.bad("INVALID_INPUT");
        }
    }
}
