package com.company.hrerp.time;

import com.company.hrerp.time.TimeDtos.*;
import java.time.*;
import java.util.*;

/** Pure, deterministic calculator. Raw events are never edited; all dispositions are retained. */
public final class AttendanceCalculator {
    private AttendanceCalculator() {}
    public static Calculation calculate(Schedule schedule,Shift shift,AttendancePolicy policy,List<Punch> events) {
        var ordered=events.stream().sorted(Comparator.comparing(Punch::occurredAt).thenComparing(Punch::recordedAt).thenComparing(Punch::id)).toList();
        List<Pair> pairs=new ArrayList<>();List<Normalized> normalized=new ArrayList<>();Set<String> exceptions=new LinkedHashSet<>();
        Punch open=null,previous=null;String previousDirection=null;Instant first=null,last=null;
        for(Punch event:ordered){
            String direction=event.punchType();
            if(direction.equals("UNKNOWN")&&previous!=null&&previous.punchType().equals("UNKNOWN")&&previous.source().equals(event.source())&&previous.sourceId().equals(event.sourceId())&&Duration.between(previous.occurredAt(),event.occurredAt()).getSeconds()<=policy.duplicateWindowSeconds()){
                normalized.add(new Normalized(event.id(),previousDirection,"NEAR_DUPLICATE"));continue;
            }
            if(direction.equals("UNKNOWN")){
                if(!policy.inferUnknownDirection()) {normalized.add(new Normalized(event.id(),"UNKNOWN","UNRESOLVED"));exceptions.add("UNKNOWN_DIRECTION");continue;}
                direction=open==null?"IN":"OUT";
            }
            // Only same-source, same-direction near duplicates are suppressed. Never erase a real OUT after IN.
            if(previous!=null && previous.source().equals(event.source()) && previous.sourceId().equals(event.sourceId())
                && previousDirection.equals(direction) && Duration.between(previous.occurredAt(),event.occurredAt()).getSeconds()<=policy.duplicateWindowSeconds()) {
                normalized.add(new Normalized(event.id(),direction,"NEAR_DUPLICATE"));continue;
            }
            previous=event;previousDirection=direction;
            if(direction.equals("IN")) {
                if(open!=null){exceptions.add("MISSING_OUT");normalized.add(new Normalized(event.id(),direction,"UNPAIRED"));continue;}
                open=event;if(first==null)first=event.occurredAt();normalized.add(new Normalized(event.id(),direction,"ACCEPTED"));
            } else if(open==null) {exceptions.add("MISSING_IN");normalized.add(new Normalized(event.id(),direction,"UNPAIRED"));}
            else if(!event.occurredAt().isAfter(open.occurredAt())){exceptions.add("INVALID_INTERVAL");normalized.add(new Normalized(event.id(),direction,"UNPAIRED"));}
            else {long minutes=Duration.between(open.occurredAt(),event.occurredAt()).toMinutes();pairs.add(new Pair(open.id(),event.id(),open.occurredAt(),event.occurredAt(),minutes));last=event.occurredAt();open=null;normalized.add(new Normalized(event.id(),direction,"ACCEPTED"));}
        }
        if(open!=null)exceptions.add("MISSING_OUT");
        int gross=Math.toIntExact(pairs.stream().mapToLong(Pair::minutes).sum());
        long offClock=0;for(int i=1;i<pairs.size();i++)offClock+=Math.max(0,Duration.between(pairs.get(i-1).outAt(),pairs.get(i).inAt()).toMinutes());
        int deduction=Math.min(gross,Math.max(0,shift.unpaidBreakMinutes()-(int)offClock));int net=gross-deduction;
        int late=first==null?0:(int)Math.max(0,Duration.between(schedule.startAt(),first).toMinutes());
        int early=last==null?0:(int)Math.max(0,Duration.between(last,schedule.endAt()).toMinutes());
        if(!shift.type().equals("FLEXIBLE")) {if(late>policy.lateGraceMinutes())exceptions.add("LATE");if(early>policy.earlyGraceMinutes())exceptions.add("EARLY_OUT");}
        int full=schedule.dayType().equals("HALF_HOLIDAY")?(policy.fullDayMinutes()+1)/2:policy.fullDayMinutes();
        int half=Math.min(full,policy.halfDayMinutes());
        if(!ordered.isEmpty() && net<full)exceptions.add("UNDER_HOURS");
        if(net>shift.expectedMinutes())exceptions.add("OVERTIME_CANDIDATE");
        String status=switch(schedule.dayType()) {case "WEEKLY_OFF"->"WEEKLY_OFF";case "HOLIDAY"->"HOLIDAY";default->net>=full?"PRESENT":net>=half?"HALF_DAY":"ABSENT";};
        if(!ordered.isEmpty() && (exceptions.contains("MISSING_IN")||exceptions.contains("MISSING_OUT")||exceptions.contains("UNKNOWN_DIRECTION")||exceptions.contains("INVALID_INTERVAL")))status="INCOMPLETE";
        if(net>0 && Set.of("HOLIDAY","WEEKLY_OFF").contains(schedule.dayType()))exceptions.add("NON_WORKING_DAY_WORK");
        return new Calculation(List.copyOf(normalized),List.copyOf(pairs),gross,deduction,net,late,early,first,last,status,List.copyOf(exceptions));
    }
}
