package com.phantomaddons.features.misckuudra.profittracker;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class IqImport {

    private IqImport() {}

    public static ProfitStore.Imported read() throws IOException {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("iq").resolve("data.json");
        if (!Files.exists(file)) return null;
        JsonElement root = JsonParser.parseString(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        JsonObject data = child(child(root, "kuudraProfit"), "lifetime");

        long gross = number(data, "grossCoins");
        long chests = number(data, "chestsOpened");
        if (chests <= 0 && gross <= 0) return null;

        ProfitStore.Imported out = new ProfitStore.Imported();
        out.runs = (int) chests;
        double price = CroesusListener.pricedAs(com.phantomaddons.PhantomConfig.PriceMode.INSTA_SELL,
                () -> CroesusListener.bazaarSellPrice(KuudraDrops.CRIMSON_ESSENCE));
        out.essenceValue = Math.min(gross, Math.round(number(data, "essence") * price));
        out.itemsValue = gross - out.essenceValue;
        out.keyCost = number(data, "keyCostCoins");
        out.kismetCost = number(data, "rerollCostCoins");
        out.timedRuns = (int) number(data, "runs");
        out.timeSeconds = number(data, "totalRunMillis") / 1000.0;
        return out;
    }

    private static JsonObject child(JsonElement of, String name) {
        if (of != null && of.isJsonObject()) {
            JsonElement c = of.getAsJsonObject().get(name);
            if (c != null && c.isJsonObject()) return c.getAsJsonObject();
        }
        return new JsonObject();
    }

    private static long number(JsonObject of, String name) {
        JsonElement e = of.get(name);
        return e != null && e.isJsonPrimitive() ? e.getAsLong() : 0;
    }
}
