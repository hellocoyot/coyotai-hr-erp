package com.company.hrerp;
import com.company.hrerp.recruitment.*;
import com.company.hrerp.recruitment.InterviewDtos.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class EvaluationRulesTest {
    private Scorecard card(){return new Scorecard(BigDecimal.ZERO,new BigDecimal("5"),true,true,List.of(new Criterion("SKILL","Skill",new BigDecimal("3"),true),new Criterion("COMMUNICATION","Communication",BigDecimal.ONE,false)),List.of("PROCEED","HOLD","REJECT"));}
    private Evaluation evaluation(Map<String,Rating> ratings){return new Evaluation(UUID.randomUUID(),1L,ratings,"PROCEED","Documented overall feedback");}
    @Test void weightedScoreUsesDecimalArithmetic(){assertThat(EvaluationRules.score(card(),evaluation(Map.of("SKILL",new Rating(new BigDecimal("4"),"Evidence"),"COMMUNICATION",new Rating(new BigDecimal("2"),""))))).isEqualByComparingTo("3.5000");}
    @Test void rejectsMissingOrInventedCriteria(){assertThatThrownBy(()->EvaluationRules.score(card(),evaluation(Map.of("SKILL",new Rating(new BigDecimal("4"),"Evidence"))))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("exactly");}
    @Test void requiresEvidenceAndConfiguredRatingRange(){assertThatThrownBy(()->EvaluationRules.score(card(),evaluation(Map.of("SKILL",new Rating(new BigDecimal("4"),""),"COMMUNICATION",new Rating(new BigDecimal("2"),""))))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("comments");assertThatThrownBy(()->EvaluationRules.score(card(),evaluation(Map.of("SKILL",new Rating(new BigDecimal("6"),"Evidence"),"COMMUNICATION",new Rating(new BigDecimal("2"),""))))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("scale");}
    @Test void rejectsDaylightSavingGapAndAmbiguousHour(){assertThatThrownBy(()->EvaluationRules.window(LocalDateTime.of(2026,3,8,2,15),LocalDateTime.of(2026,3,8,3,30),"America/New_York")).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("daylight-saving");assertThatThrownBy(()->EvaluationRules.window(LocalDateTime.of(2026,11,1,1,15),LocalDateTime.of(2026,11,1,2,30),"America/New_York")).isInstanceOf(IllegalArgumentException.class);}
    @Test void resolvesOvernightInterviewToUtc(){var time=EvaluationRules.window(LocalDateTime.of(2026,11,28,22,0),LocalDateTime.of(2026,11,29,2,0),"Asia/Kolkata");assertThat(time.start()).isEqualTo(Instant.parse("2026-11-28T16:30:00Z"));assertThat(Duration.between(time.start(),time.end())).isEqualTo(Duration.ofHours(4));}
    @Test void rejectsInvalidTimeZoneAndNonpositiveWindow(){assertThatThrownBy(()->EvaluationRules.window(LocalDateTime.of(2026,11,28,10,0),LocalDateTime.of(2026,11,28,9,0),"Asia/Kolkata")).isInstanceOf(IllegalArgumentException.class);assertThatThrownBy(()->EvaluationRules.window(LocalDateTime.of(2026,11,28,10,0),LocalDateTime.of(2026,11,28,11,0),"Not/AZone")).isInstanceOf(IllegalArgumentException.class);}
}
