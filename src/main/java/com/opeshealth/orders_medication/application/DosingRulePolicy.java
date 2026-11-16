package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.domain.DosingSuggestions.Band;
import com.opeshealth.orders_medication.domain.DosingSuggestions.Block;
import com.opeshealth.orders_medication.domain.DosingSuggestions.Params;
import com.opeshealth.orders_medication.domain.DosingSuggestions.Regimen;
import com.opeshealth.orders_medication.domain.DosingSuggestions.RegimenSpec;
import com.opeshealth.platform.application.RuleFamilyDefinition;
import com.opeshealth.platform.application.RuleJson;
import com.opeshealth.platform.application.RuleJson.ParamsException;
import com.opeshealth.platform.application.RulePolicies;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The dosing suggestion rule family (BR-008, BR-009) as configurable, versioned data (D1206): who counts as a paediatric patient (age and weight), the starting values and
 * every regimen (weight bands, doses, quantities, durations, instructions, wording). The clinic's drug-identifier to regimen MAP stays its own signed table. There is still no
 * allergy, interaction, renal or maximum-dose check and no parameter can create one: results stay decision support for a clinician. Default = {@link Params#legacy()}.
 */
public class DosingRulePolicy implements RuleFamilyDefinition {
    public static final String FAMILY = "dosing_suggestions";

    @Override public String key() { return FAMILY; }
    @Override public String rule() { return "BR-008, BR-009"; }
    @Override public Map<String, Object> defaults() { return toMap(Params.legacy()); }
    @Override public void validate(Map<String, Object> params) { parse(params); }

    public record Resolved(Params params, int versionNo, String label) {}

    public static Resolved resolve(RulePolicies policies, TenantContext ctx, Instant at) {
        RulePolicies.Policy p = policies.resolve(ctx, FAMILY, at);
        return new Resolved(p.isDefault() ? Params.legacy() : parse(p.params()), p.versionNo(), p.label());
    }

    // ---- parse --------------------------------------------------------------------------------------------------------------------------------------------------
    public static Params parse(Map<String, Object> raw) {
        RuleJson j = RuleJson.root(raw).only("paediatricAgeBelowYears", "paediatricWeightBelowKg", "defaults", "regimens");
        int age = j.integer("paediatricAgeBelowYears");
        double kg = j.num("paediatricWeightBelowKg");
        if (age < 0 || age > 150) throw new ParamsException("params.paediatricAgeBelowYears: must be 0-150");
        if (kg < 0 || kg > 500) throw new ParamsException("params.paediatricWeightBelowKg: must be 0-500");
        Block defaults = block(j.obj("defaults"));
        if (defaults.suitable() == null || defaults.dosage() == null || defaults.frequency() == null || defaults.durationDays() == null || defaults.quantityDispensed() == null || defaults.instructions() == null || defaults.formulaReason() == null)
            throw new ParamsException("params.defaults: suitable, dosage, frequency, durationDays, quantityDispensed, instructions and formulaReason are all required");
        RuleJson r = j.obj("regimens");
        List<String> names = new ArrayList<>();
        for (Regimen g : Regimen.values()) names.add(g.name());
        r.only(names.toArray(new String[0]));
        Map<Regimen, RegimenSpec> out = new EnumMap<>(Regimen.class);
        for (Regimen g : Regimen.values()) out.put(g, spec(r.obj(g.name())));
        return new Params(age, kg, defaults, out);
    }

    private static RegimenSpec spec(RuleJson j) {
        j.only("base", "weightBands", "contraindicatedBelowAge", "contraindicated", "pediatric", "pediatricWeightBands", "adult", "doseMgPerKg", "doseDivisor");
        Integer contra = j.integerOrNull("contraindicatedBelowAge");
        if (contra != null && (contra < 0 || contra > 150)) throw new ParamsException(j.path() + ".contraindicatedBelowAge: must be 0-150");
        Double perKg = j.numOrNull("doseMgPerKg"), div = j.numOrNull("doseDivisor");
        if ((perKg != null && (perKg < 0 || perKg > 10000)) || (div != null && (div <= 0 || div > 100))) throw new ParamsException(j.path() + ": doseMgPerKg must be 0-10000 and doseDivisor above 0 and at most 100");
        return new RegimenSpec(j.has("base") ? block(j.obj("base")) : null, j.has("weightBands") ? bands(j, "weightBands") : null, contra, j.has("contraindicated") ? block(j.obj("contraindicated")) : null,
                j.has("pediatric") ? block(j.obj("pediatric")) : null, j.has("pediatricWeightBands") ? bands(j, "pediatricWeightBands") : null, j.has("adult") ? block(j.obj("adult")) : null, perKg, div);
    }

    private static List<Band> bands(RuleJson parent, String key) {
        List<Band> out = new ArrayList<>();
        Double last = null;
        boolean sawOpen = false;
        List<RuleJson> list = parent.list(key);
        if (list.size() > 20) throw new ParamsException(parent.path() + "." + key + ": too many bands (max 20)");
        for (RuleJson b : list) {
            b.only("belowKg", "block");
            if (sawOpen) throw new ParamsException(b.path() + ": no band may follow the catch-all band (belowKg omitted)");
            Double below = b.numOrNull("belowKg");
            if (below == null) sawOpen = true;
            else {
                if (below <= 0 || below > 500) throw new ParamsException(b.path() + ".belowKg: must be above 0 and at most 500");
                if (last != null && below <= last) throw new ParamsException(b.path() + ".belowKg: bands must be in ascending order");
                last = below;
            }
            out.add(new Band(below, block(b.obj("block"))));
        }
        return List.copyOf(out);
    }

    private static Block block(RuleJson j) {
        j.only("suitable", "dosage", "frequency", "durationDays", "quantityDispensed", "instructions", "formulaReason", "warningNote", "pediatricRegimen");
        Integer days = j.integerOrNull("durationDays"), qty = j.integerOrNull("quantityDispensed");
        if (days != null && (days < 0 || days > 3650)) throw new ParamsException(j.path() + ".durationDays: must be 0-3650");
        if (qty != null && (qty < 0 || qty > 100000)) throw new ParamsException(j.path() + ".quantityDispensed: must be 0-100000");
        for (String f : new String[] {"dosage", "frequency", "instructions", "formulaReason", "warningNote"}) if (j.has(f) && j.str(f).isBlank()) throw new ParamsException(j.path() + "." + f + ": must not be empty");
        return new Block(j.boolOrNull("suitable"), j.strOrNull("dosage"), j.strOrNull("frequency"), days, qty, j.strOrNull("instructions"), j.strOrNull("formulaReason"), j.strOrNull("warningNote"), j.boolOrNull("pediatricRegimen"));
    }

    // ---- render -------------------------------------------------------------------------------------------------------------------------------------------------
    public static Map<String, Object> toMap(Params p) {
        Map<String, Object> regimens = new LinkedHashMap<>();
        for (Regimen g : Regimen.values()) regimens.put(g.name(), spec(p.regimens().get(g)));
        return RuleJson.map("paediatricAgeBelowYears", p.paediatricAgeBelowYears(), "paediatricWeightBelowKg", RuleJson.n(p.paediatricWeightBelowKg()), "defaults", block(p.defaults()), "regimens", regimens);
    }

    private static Map<String, Object> spec(RegimenSpec s) {
        return RuleJson.map("base", s.base() == null ? null : block(s.base()), "weightBands", s.weightBands() == null ? null : bands(s.weightBands()), "contraindicatedBelowAge", s.contraindicatedBelowAge(),
                "contraindicated", s.contraindicated() == null ? null : block(s.contraindicated()), "pediatric", s.pediatric() == null ? null : block(s.pediatric()),
                "pediatricWeightBands", s.pediatricWeightBands() == null ? null : bands(s.pediatricWeightBands()), "adult", s.adult() == null ? null : block(s.adult()),
                "doseMgPerKg", s.doseMgPerKg() == null ? null : RuleJson.n(s.doseMgPerKg()), "doseDivisor", s.doseDivisor() == null ? null : RuleJson.n(s.doseDivisor()));
    }

    private static List<Object> bands(List<Band> bands) {
        List<Object> out = new ArrayList<>();
        for (Band b : bands) out.add(RuleJson.map("belowKg", b.belowKg() == null ? null : RuleJson.n(b.belowKg()), "block", block(b.block())));
        return out;
    }

    private static Map<String, Object> block(Block b) {
        return RuleJson.map("suitable", b.suitable(), "dosage", b.dosage(), "frequency", b.frequency(), "durationDays", b.durationDays(), "quantityDispensed", b.quantityDispensed(), "instructions", b.instructions(),
                "formulaReason", b.formulaReason(), "warningNote", b.warningNote(), "pediatricRegimen", b.pediatricRegimen());
    }
}
