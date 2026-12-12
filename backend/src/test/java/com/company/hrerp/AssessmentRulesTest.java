package com.company.hrerp;
import com.company.hrerp.recruitment.AssessmentRules;
import com.company.hrerp.recruitment.AssessmentDtos.*;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class AssessmentRulesTest {
    private Template template(){return new Template("PRACTICAL",new BigDecimal("100"),new BigDecimal("60"),60,List.of(new Criterion("PRACTICAL","Practical task",new BigDecimal("80"),true),new Criterion("EXPLANATION","Explanation",new BigDecimal("20"),false)));}
    @Test void sumsExactCriterionMarks(){assertThat(AssessmentRules.score(template(),new Result(UUID.randomUUID(),0L,Map.of("PRACTICAL",new Mark(new BigDecimal("50.25"),"Evidence"),"EXPLANATION",new Mark(new BigDecimal("15.50"),"")),"Recorded result"))).isEqualByComparingTo("65.75");}
    @Test void requiresCompleteFrozenCriteria(){assertThatThrownBy(()->AssessmentRules.score(template(),new Result(UUID.randomUUID(),0L,Map.of("PRACTICAL",new Mark(new BigDecimal("50"),"Evidence")),"Recorded result"))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("exactly");}
    @Test void rejectsMarksOutsideCriterionRange(){assertThatThrownBy(()->AssessmentRules.score(template(),new Result(UUID.randomUUID(),0L,Map.of("PRACTICAL",new Mark(new BigDecimal("81"),"Evidence"),"EXPLANATION",new Mark(BigDecimal.ZERO,"")),"Recorded result"))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("range");}
    @Test void rejectsInconsistentTemplateTotals(){assertThatThrownBy(()->AssessmentRules.validate(new Template("PRACTICAL",new BigDecimal("99"),new BigDecimal("60"),60,template().criteria()))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("sum exactly");}
    @Test void requiresMandatoryCriterionEvidence(){assertThatThrownBy(()->AssessmentRules.score(template(),new Result(UUID.randomUUID(),0L,Map.of("PRACTICAL",new Mark(new BigDecimal("50"),""),"EXPLANATION",new Mark(new BigDecimal("15"),"")),"Recorded result"))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("evidence");}
}
