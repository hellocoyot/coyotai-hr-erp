package com.company.hrerp.payroll;

import com.company.hrerp.payroll.PayrollDtos.Component;
import java.math.*;
import java.util.*;

/** Pure decimal component engine reused by previews and saved payroll calculations. */
public final class SalaryCalculator {
    private SalaryCalculator() {}
    public record Entry(String code,String name,UUID componentVersionId,Component rule,BigDecimal amount) {}
    public record Line(String code,String name,UUID componentVersionId,String type,BigDecimal amount,String explanation) {}
    public record Result(List<Line> lines,BigDecimal gross,BigDecimal deductions,BigDecimal net,BigDecimal employerContributions,BigDecimal employerCost) {}
    public static void validate(List<Entry> entries) {ordered(entries);}
    private static List<Entry> ordered(List<Entry> entries){
        if(entries==null||entries.isEmpty()||entries.size()>60)throw new IllegalArgumentException("A structure requires 1–60 components.");
        Map<String,Entry> all=new LinkedHashMap<>();
        for(Entry e:entries){if(all.put(e.code(),e)!=null)throw new IllegalArgumentException("Duplicate component "+e.code());validateRule(e.rule());}
        List<Entry> order=new ArrayList<>();Set<String> visiting=new HashSet<>(),done=new HashSet<>();
        for(Entry e:entries)visit(e,all,visiting,done,order);return order;
    }
    public static void validateRule(Component c){
        if(c==null||!Set.of("EARNING","DEDUCTION","EMPLOYER","INFORMATION").contains(c.type())||!Set.of("FIXED","PERCENTAGE","FORMULA","MANUAL").contains(c.method())||c.prorate()==null)throw new IllegalArgumentException("Unsupported component rule.");
        if(c.method().equals("FORMULA"))DecimalFormula.references(c.expression());else if(c.expression()!=null&&!c.expression().isBlank())throw new IllegalArgumentException("Only formula components accept an expression.");
        if(c.method().equals("PERCENTAGE")){if(c.referenceCode()==null||!c.referenceCode().matches("[A-Z][A-Z0-9_]{1,39}")||c.percentage()==null||c.percentage().signum()<0||c.percentage().compareTo(new BigDecimal("1000"))>0)throw new IllegalArgumentException("A percentage requires a component reference and rate.");}
        else if(c.referenceCode()!=null||c.percentage()!=null)throw new IllegalArgumentException("Reference and percentage are only valid for percentage components.");
        if(c.prorate()&&!c.method().equals("FIXED"))throw new IllegalArgumentException("Proration applies to fixed components; derived components already use prorated values.");
    }
    private static Set<String> dependencies(Component c){return c.method().equals("FORMULA")?DecimalFormula.references(c.expression()):c.method().equals("PERCENTAGE")?Set.of(c.referenceCode()):Set.of();}
    private static void visit(Entry e,Map<String,Entry> all,Set<String> visiting,Set<String> done,List<Entry> out){
        if(done.contains(e.code()))return;if(!visiting.add(e.code()))throw new IllegalArgumentException("Circular component dependency involving "+e.code());
        for(String dependency:dependencies(e.rule())){Entry d=all.get(dependency);if(d==null)throw new IllegalArgumentException("Unknown component reference "+dependency);visit(d,all,visiting,done,out);}
        visiting.remove(e.code());done.add(e.code());out.add(e);
    }
    public static Result calculate(List<Entry> entries,Map<String,BigDecimal> overrides,Map<String,BigDecimal> approvedInputs,BigDecimal factor,RoundingMode rounding){
        if(factor==null||factor.signum()<0||factor.compareTo(BigDecimal.ONE)>0)throw new IllegalArgumentException("Payable factor must be between zero and one.");
        List<Entry> order=ordered(entries);Map<String,Entry> indexed=new HashMap<>();order.forEach(e->indexed.put(e.code(),e));
        for(var v:overrides.entrySet())if(!indexed.containsKey(v.getKey())||!indexed.get(v.getKey()).rule().method().equals("FIXED"))throw new IllegalArgumentException("Employee overrides must reference fixed components in the structure.");
        for(var v:approvedInputs.entrySet())if(!indexed.containsKey(v.getKey())||!indexed.get(v.getKey()).rule().method().equals("MANUAL"))throw new IllegalArgumentException("Inputs must reference manual components in the structure.");
        Map<String,BigDecimal> values=new HashMap<>();List<Line> lines=new ArrayList<>();BigDecimal gross=BigDecimal.ZERO,deductions=BigDecimal.ZERO,employer=BigDecimal.ZERO;
        for(Entry e:order){Component c=e.rule();BigDecimal value;String explanation;
            switch(c.method()){
                case "FIXED" -> {BigDecimal amount=overrides.getOrDefault(e.code(),e.amount());validMoney(amount);value=c.prorate()?amount.multiply(factor):amount;explanation=amount.toPlainString()+(c.prorate()?" × payable factor "+factor.toPlainString():" fixed");}
                case "PERCENTAGE" -> {value=values.get(c.referenceCode()).multiply(c.percentage()).divide(new BigDecimal("100"));explanation=c.percentage().toPlainString()+"% of "+c.referenceCode();}
                case "FORMULA" -> {value=DecimalFormula.evaluate(c.expression(),values::get);explanation=c.expression();}
                case "MANUAL" -> {value=approvedInputs.getOrDefault(e.code(),BigDecimal.ZERO);explanation="Approved period inputs";}
                default -> throw new IllegalArgumentException("Unsupported method");
            }
            validMoney(value);value=value.setScale(2,rounding);values.put(e.code(),value);lines.add(new Line(e.code(),e.name(),e.componentVersionId(),c.type(),value,explanation));
            switch(c.type()){case "EARNING" -> gross=gross.add(value);case "DEDUCTION" -> deductions=deductions.add(value);case "EMPLOYER" -> employer=employer.add(value);default -> {}}
        }
        return new Result(List.copyOf(lines),gross.setScale(2),deductions.setScale(2),gross.subtract(deductions).setScale(2),employer.setScale(2),gross.add(employer).setScale(2));
    }
    private static void validMoney(BigDecimal value){if(value==null||value.signum()<0||value.abs().compareTo(new BigDecimal("999999999999"))>0)throw new IllegalArgumentException("Component amount is negative, missing or exceeds supported range.");}
}
