package game.items;

import game.util.ResourceId;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Niemutowalny opis przedmiotu wczytany z JSON (po walidacji). {@link ItemType} jest uchwytem do aktualnej definicji. */
public final class ItemDefinition {
    public ResourceId id;
    public String source = "summit";               // "summit" albo id moda
    public List<String> legacyNames = Collections.emptyList();
    public String nameKey, descKey;
    public ItemType.Cat category = ItemType.Cat.TOOLS;
    public float weight;
    public int maxStack = 1;
    public float maxDurability;
    public ChargeType chargeType = ChargeType.NONE;
    public float maxCharge;
    public float chargeWeightKg;
    public ItemType.Slot slot;
    public ItemType.Use use = ItemType.Use.NONE;
    public int color = 0xFFB0B8C0;
    public ResourceId icon;                         // moze byc null (ikona rysowana proceduralnie)
    public ResourceId model;                        // opcjonalny model 3D (zarezerwowane, nieuzywane przez renderer)
    public Set<String> actions = new LinkedHashSet<>();
    public Map<String, Double> props = new LinkedHashMap<>();
    public Set<String> ignoredProps = new LinkedHashSet<>();
}
