package com.company.hrerp.recruitment;

import com.company.hrerp.recruitment.RecruitmentDtos.*;
import java.util.*;

public final class PipelineRules {
    private PipelineRules() {}
    public static void validate(Pipeline p){
        Map<String,Stage> stages=new LinkedHashMap<>();for(Stage stage:p.stages()){if(stages.put(stage.code(),stage)!=null)throw new IllegalArgumentException("Stage codes must be unique.");if(new HashSet<>(stage.allowedNext()).size()!=stage.allowedNext().size())throw new IllegalArgumentException("Duplicate stage transition.");if(Set.of("REJECTED","WITHDRAWN").contains(stage.kind())&&!stage.allowedNext().isEmpty())throw new IllegalArgumentException("Rejected/withdrawn stages must be terminal.");}
        Stage initial=stages.get(p.initialStage());if(initial==null||!initial.kind().equals("STANDARD")||initial.evaluationRequired()||initial.assessmentRequired())throw new IllegalArgumentException("The initial stage must be a standard stage without evaluation gates.");
        for(Stage stage:p.stages())for(String next:stage.allowedNext())if(!stages.containsKey(next)||stage.code().equals(next))throw new IllegalArgumentException("Every transition must reference a different configured stage.");
        Set<String> reached=new HashSet<>();Deque<String> queue=new ArrayDeque<>();queue.add(p.initialStage());while(!queue.isEmpty()){String code=queue.removeFirst();if(reached.add(code))queue.addAll(stages.get(code).allowedNext());}if(reached.size()!=stages.size())throw new IllegalArgumentException("Every stage must be reachable from the initial stage.");
    }
    public static Stage stage(Pipeline p,String code){return p.stages().stream().filter(s->s.code().equals(code)).findFirst().orElseThrow(()->new IllegalArgumentException("Stage is not part of the frozen application pipeline."));}
    public static Stage transition(Pipeline p,String from,String to){Stage current=stage(p,from),next=stage(p,to);if(!Set.of("STANDARD","HOLD").contains(current.kind()))throw new IllegalArgumentException("This protected or terminal stage requires its controlled lifecycle workflow.");if(!current.allowedNext().contains(to))throw new IllegalArgumentException("This stage transition is not configured.");if(!Set.of("STANDARD","HOLD","REJECTED","WITHDRAWN").contains(next.kind()))throw new IllegalArgumentException("This protected stage requires its selection, offer or joining workflow.");return next;}
}
