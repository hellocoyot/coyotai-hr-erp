package com.company.hrerp;

import com.company.hrerp.payroll.*;
import com.company.hrerp.payroll.PayrollDtos.Component;
import java.math.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class SalaryCalculatorTest {
    private Component fixed(String type,boolean prorate){return new Component(type,"FIXED",prorate,null,null,null,"UNASSESSED");}
    private SalaryCalculator.Entry entry(String code,Component rule,String amount){return new SalaryCalculator.Entry(code,code,UUID.randomUUID(),rule,new BigDecimal(amount));}
    private SalaryCalculator.Result calculate(List<SalaryCalculator.Entry> entries,String factor){return SalaryCalculator.calculate(entries,Map.of(),Map.of(),new BigDecimal(factor),RoundingMode.HALF_UP);}
    @Test void fixedPercentageAndEmployerContributionsRemainSeparate(){
        var lines=List.of(entry("BASIC",fixed("EARNING",true),"25000"),entry("HRA",new Component("EARNING","PERCENTAGE",false,null,"BASIC",new BigDecimal("40"),"UNASSESSED"),"0"),entry("ALLOWANCE",fixed("EARNING",true),"5000"),entry("RECOVERY",fixed("DEDUCTION",false),"1000"),entry("EMPLOYER",fixed("EMPLOYER",true),"2000"),entry("CTC_INFO",fixed("INFORMATION",false),"99999"));
        var result=calculate(lines,"1");assertThat(result.gross()).isEqualByComparingTo("40000");assertThat(result.net()).isEqualByComparingTo("39000");assertThat(result.employerCost()).isEqualByComparingTo("42000");
    }
    @Test void dependentComponentsUseProratedBaseWithoutDoubleProration(){var result=calculate(List.of(entry("BASIC",fixed("EARNING",true),"30000"),entry("HRA",new Component("EARNING","PERCENTAGE",false,null,"BASIC",new BigDecimal("40"),"X"),"0")),"0.5");assertThat(result.gross()).isEqualByComparingTo("21000");}
    @Test void formulasResolveInDependencyOrderRegardlessOfDisplayOrder(){var result=calculate(List.of(entry("TOTAL",new Component("INFORMATION","FORMULA",false,"(BASIC + HRA) / 3",null,null,"X"),"0"),entry("HRA",new Component("EARNING","PERCENTAGE",false,null,"BASIC",new BigDecimal("40"),"X"),"0"),entry("BASIC",fixed("EARNING",true),"100")),"1");assertThat(result.lines().getLast().amount()).isEqualByComparingTo("46.67");}
    @Test void circularDependencyIsRejected(){assertThatThrownBy(()->calculate(List.of(entry("AA",new Component("EARNING","FORMULA",false,"BB * 2",null,null,"X"),"0"),entry("BB",new Component("EARNING","FORMULA",false,"AA + 1",null,null,"X"),"0")),"1")).hasMessageContaining("Circular");}
    @Test void unknownReferenceIsRejected(){assertThatThrownBy(()->calculate(List.of(entry("AA",new Component("EARNING","FORMULA",false,"MISSING + 1",null,null,"X"),"0")),"1")).hasMessageContaining("Unknown");}
    @Test void scriptAndFunctionCallsAreRejected(){for(String input:List.of("Runtime.exec(1)","BASIC; DROP TABLE x", "Math.max(1,2)","1e100","AA[0]"))assertThatThrownBy(()->DecimalFormula.references(input)).isInstanceOf(IllegalArgumentException.class);}
    @Test void divisionByZeroIsRejectedAtEvaluation(){assertThatThrownBy(()->DecimalFormula.evaluate("100 / (AA - AA)",k->BigDecimal.TEN)).hasMessageContaining("Division by zero");}
    @Test void deeplyNestedAndOversizedFormulasAreRejected(){assertThatThrownBy(()->DecimalFormula.references("(".repeat(25)+"1"+")".repeat(25))).hasMessageContaining("complexity");assertThatThrownBy(()->DecimalFormula.references("1+".repeat(251))).isInstanceOf(IllegalArgumentException.class);}
    @Test void duplicateComponentsAreRejected(){assertThatThrownBy(()->calculate(List.of(entry("AA",fixed("EARNING",true),"1"),entry("AA",fixed("EARNING",true),"2")),"1")).hasMessageContaining("Duplicate");}
    @Test void manualAmountsRequireExplicitApprovedInputs(){var manual=entry("BONUS",new Component("EARNING","MANUAL",false,null,null,null,"X"),"0");assertThat(calculate(List.of(manual),"1").net()).isEqualByComparingTo("0");assertThat(SalaryCalculator.calculate(List.of(manual),Map.of(),Map.of("BONUS",new BigDecimal("15.45")),BigDecimal.ONE,RoundingMode.HALF_UP).net()).isEqualByComparingTo("15.45");}
    @Test void fixedOverridesDoNotMutateStructure(){var lines=List.of(entry("AA",fixed("EARNING",true),"100"));assertThat(SalaryCalculator.calculate(lines,Map.of("AA",new BigDecimal("150")),Map.of(),BigDecimal.ONE,RoundingMode.HALF_UP).net()).isEqualByComparingTo("150");assertThat(calculate(lines,"1").net()).isEqualByComparingTo("100");}
    @Test void roundingPolicyIsExplicit(){var lines=List.of(entry("AA",fixed("EARNING",true),"1.005"));assertThat(calculate(lines,"1").net()).isEqualByComparingTo("1.01");assertThat(SalaryCalculator.calculate(lines,Map.of(),Map.of(),BigDecimal.ONE,RoundingMode.HALF_EVEN).net()).isEqualByComparingTo("1.00");}
    @Test void negativeNetRemainsVisibleForPayrollValidation(){assertThat(calculate(List.of(entry("AA",fixed("EARNING",false),"10"),entry("BB",fixed("DEDUCTION",false),"20")),"1").net()).isEqualByComparingTo("-10");}
    @Test void negativeComponentAndOutOfRangeFactorsAreRejected(){assertThatThrownBy(()->calculate(List.of(entry("AA",fixed("EARNING",true),"-1")),"1")).hasMessageContaining("negative");assertThatThrownBy(()->calculate(List.of(entry("AA",fixed("EARNING",true),"1")),"1.1")).hasMessageContaining("factor");}
    @Test void unpaidLeaveAndAbsenceAreNotCountedTwice(){assertThat(PayrollAttendance.unpaid("ON_LEAVE",BigDecimal.ONE,BigDecimal.ONE)).isEqualByComparingTo("1");assertThat(PayrollAttendance.unpaid("ABSENT",new BigDecimal("0.5"),new BigDecimal("0.5"))).isEqualByComparingTo("1");assertThat(PayrollAttendance.unpaid("PRESENT",new BigDecimal("0.5"),new BigDecimal("0.5"))).isEqualByComparingTo("0.5");}
    @Test void paidHalfLeaveAndHalfAttendanceUseRemainingWorkWindow(){assertThat(PayrollAttendance.unpaid("HALF_DAY",new BigDecimal("0.5"),BigDecimal.ZERO)).isEqualByComparingTo("0.25");assertThat(PayrollAttendance.unpaid("ABSENT",new BigDecimal("0.5"),BigDecimal.ZERO)).isEqualByComparingTo("0.5");}
    @Test void incompleteAttendanceAndConflictingLeaveCannotProducePayableDays(){assertThatThrownBy(()->PayrollAttendance.unpaid("INCOMPLETE",BigDecimal.ZERO,BigDecimal.ZERO)).isInstanceOf(IllegalArgumentException.class);assertThatThrownBy(()->PayrollAttendance.unpaid("ON_LEAVE",BigDecimal.ONE,new BigDecimal("1.5"))).isInstanceOf(IllegalArgumentException.class);}
}
