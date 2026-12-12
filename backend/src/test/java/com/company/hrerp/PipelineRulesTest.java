package com.company.hrerp;

import com.company.hrerp.recruitment.*;
import com.company.hrerp.recruitment.RecruitmentDtos.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class PipelineRulesTest {
    private Stage stage(String code,String kind,String... next){return new Stage(code,code,kind,List.of(next),false,false);}
    @Test void configurablePipelineAllowsItsConfiguredStandardTransition(){var p=new Pipeline("RECEIVED",List.of(stage("RECEIVED","STANDARD","SCREENING"),stage("SCREENING","STANDARD","REJECTED"),stage("REJECTED","REJECTED")));PipelineRules.validate(p);assertThat(PipelineRules.transition(p,"RECEIVED","SCREENING").code()).isEqualTo("SCREENING");}
    @Test void unknownTransitionAndUnreachableStagesAreRejected(){assertThatThrownBy(()->PipelineRules.validate(new Pipeline("RECEIVED",List.of(stage("RECEIVED","STANDARD","UNKNOWN"))))).hasMessageContaining("configured");assertThatThrownBy(()->PipelineRules.validate(new Pipeline("RECEIVED",List.of(stage("RECEIVED","STANDARD"),stage("ORPHAN","STANDARD"))))).hasMessageContaining("reachable");}
    @Test void duplicateAndSelfTransitionsAreRejected(){assertThatThrownBy(()->PipelineRules.validate(new Pipeline("RECEIVED",List.of(stage("RECEIVED","STANDARD","RECEIVED"))))).hasMessageContaining("different");assertThatThrownBy(()->PipelineRules.validate(new Pipeline("RECEIVED",List.of(stage("RECEIVED","STANDARD"),stage("RECEIVED","STANDARD"))))).hasMessageContaining("unique");}
    @Test void selectedAndOfferStagesCannotBeReachedByGenericMove(){var p=new Pipeline("RECEIVED",List.of(stage("RECEIVED","STANDARD","PICKED"),stage("PICKED","SELECTED","OFFERED"),stage("OFFERED","OFFER_RELEASED")));PipelineRules.validate(p);assertThatThrownBy(()->PipelineRules.transition(p,"RECEIVED","PICKED")).hasMessageContaining("protected");}
    @Test void rejectionAndWithdrawalCannotHaveOutgoingTransitions(){assertThatThrownBy(()->PipelineRules.validate(new Pipeline("RECEIVED",List.of(stage("RECEIVED","STANDARD","REJECTED"),stage("REJECTED","REJECTED","RECEIVED"))))).hasMessageContaining("terminal");}
    @Test void initialStageCannotRequireAnUnperformedEvaluation(){assertThatThrownBy(()->PipelineRules.validate(new Pipeline("RECEIVED",List.of(new Stage("RECEIVED","Received","STANDARD",List.of(),true,false))))).hasMessageContaining("initial");}
    @Test void selectedApplicationsCannotBeRetractedThroughGenericStageMoves(){var p=new Pipeline("RECEIVED",List.of(stage("RECEIVED","STANDARD","SELECTED"),stage("SELECTED","SELECTED","REJECTED"),stage("REJECTED","REJECTED")));PipelineRules.validate(p);assertThatThrownBy(()->PipelineRules.transition(p,"SELECTED","REJECTED")).hasMessageContaining("controlled lifecycle");}
}
