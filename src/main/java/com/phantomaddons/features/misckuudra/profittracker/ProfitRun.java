package com.phantomaddons.features.misckuudra.profittracker;

import com.phantomaddons.PhantomConfig;

import java.util.Map;

public class ProfitRun {
    public long timestamp;      // System.currentTimeMillis() when the chest was collected
    public long durationMs;     // run duration (SUPPLIES → END phase), 0 if not tracked
    public int  tier;           // Kuudra tier (1-5), 0 if unknown
    public long itemsValue;     // AH value of armor/weapons (or 0 if using salvage mode)
    public long attributeValue; // AH value of attribute shards
    public long essenceValue;   // coin value of Crimson Essence (from drops + salvaged armor)
    public long keyCost;        // coin cost of key(s) used this run
    public long kismetCost;     // coin cost of Kismet Feathers used this run (negative on HUD)
    public long wheelCost;      // coin cost of Wheel of Fate used this run (negative on HUD)

    public static class Values {
        public long itemsValue, attributeValue, essenceValue, keyCost, kismetCost, wheelCost;
    }

    public Map<PhantomConfig.PriceMode, Values> prices;

    public ProfitRun() {}

    public Values at(PhantomConfig.PriceMode mode) {
        Values v = prices == null ? null : prices.get(mode);
        if (v != null) return v;
        v = new Values();
        v.itemsValue = itemsValue;
        v.attributeValue = attributeValue;
        v.essenceValue = essenceValue;
        v.keyCost = keyCost;
        v.kismetCost = kismetCost;
        v.wheelCost = wheelCost;
        return v;
    }

    public long totalGains()    { return itemsValue + attributeValue + essenceValue; }
    public long totalExpenses() { return keyCost + kismetCost + wheelCost; }
    public long profit()        { return totalGains() - totalExpenses(); }
}
