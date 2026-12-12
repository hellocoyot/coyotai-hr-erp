package com.company.hrerp;

import com.company.hrerp.time.AttendanceCalculator;
import com.company.hrerp.time.TimeDtos.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class AttendanceCalculatorTest {
    private final Instant start=Instant.parse("2026-11-02T22:00:00Z");
    private Schedule schedule(String day){return new Schedule(UUID.randomUUID(),UUID.randomUUID(),"Synthetic","TEST",LocalDate.of(2026,11,2),null,null,null,"UTC",start,start.plusSeconds(8*3600),day,null,null,null,null,"Night","Test");}
    private Shift shift(){return new Shift("OVERNIGHT",LocalTime.of(22,0),LocalTime.of(6,0),420,60,120,120,600);}
    private AttendancePolicy policy(boolean infer){return new AttendancePolicy(420,210,15,10,30,true,infer);}
    private Punch punch(String direction,int minute){return new Punch(UUID.randomUUID(),"BIOMETRIC","reader1",UUID.randomUUID().toString(),direction,start.plusSeconds(minute*60L),start.plusSeconds(100000));}
    private Calculation calculate(String day,Punch... punches){return AttendanceCalculator.calculate(schedule(day),shift(),policy(false),List.of(punches));}
    @Test void overnightIsOneWorkDate(){var c=calculate("WORKING",punch("IN",0),punch("OUT",480));assertThat(c.status()).isEqualTo("PRESENT");assertThat(c.netMinutes()).isEqualTo(420);assertThat(c.pairs()).hasSize(1);}
    @Test void multipleIntervalsDoNotDoubleDeductBreaks(){var c=calculate("WORKING",punch("IN",0),punch("OUT",240),punch("IN",300),punch("OUT",480));assertThat(c.netMinutes()).isEqualTo(420);assertThat(c.breakMinutes()).isZero();assertThat(c.pairs()).hasSize(2);}
    @Test void partialOffClockBreakDeductsOnlyRemainder(){var c=calculate("WORKING",punch("IN",0),punch("OUT",240),punch("IN",270),punch("OUT",480));assertThat(c.netMinutes()).isEqualTo(420);assertThat(c.breakMinutes()).isEqualTo(30);}
    @Test void missingOutRemainsUnresolved(){var c=calculate("WORKING",punch("IN",0));assertThat(c.status()).isEqualTo("INCOMPLETE");assertThat(c.exceptions()).contains("MISSING_OUT");}
    @Test void missingInRemainsUnresolved(){var c=calculate("WORKING",punch("OUT",480));assertThat(c.status()).isEqualTo("INCOMPLETE");assertThat(c.exceptions()).contains("MISSING_IN");}
    @Test void sameDirectionNearDuplicateIsRetainedWithDisposition(){Punch in=punch("IN",0);Punch duplicate=new Punch(UUID.randomUUID(),"BIOMETRIC","reader1","duplicate","IN",start.plusSeconds(10),start.plusSeconds(100000));var c=calculate("WORKING",in,duplicate,punch("OUT",480));assertThat(c.status()).isEqualTo("PRESENT");assertThat(c.normalized()).extracting(Normalized::disposition).contains("NEAR_DUPLICATE");}
    @Test void unknownDirectionsRequireExplicitPolicy(){var c=calculate("WORKING",punch("UNKNOWN",0),punch("UNKNOWN",480));assertThat(c.status()).isEqualTo("INCOMPLETE");assertThat(c.exceptions()).contains("UNKNOWN_DIRECTION");}
    @Test void configuredAlternationPreservesDirections(){var c=AttendanceCalculator.calculate(schedule("WORKING"),shift(),policy(true),List.of(punch("UNKNOWN",0),punch("UNKNOWN",480)));assertThat(c.status()).isEqualTo("PRESENT");assertThat(c.normalized()).extracting(Normalized::direction).containsExactly("IN","OUT");}
    @Test void nearDuplicateUnknownCannotBecomeAnArtificialOut(){var c=AttendanceCalculator.calculate(schedule("WORKING"),shift(),policy(true),List.of(punch("UNKNOWN",0),punch("UNKNOWN",0),punch("UNKNOWN",480)));assertThat(c.status()).isEqualTo("PRESENT");assertThat(c.pairs()).hasSize(1);assertThat(c.netMinutes()).isEqualTo(420);assertThat(c.normalized()).extracting(Normalized::disposition).contains("NEAR_DUPLICATE");}
    @Test void presentCanAlsoBeLate(){var c=calculate("WORKING",punch("IN",20),punch("OUT",500));assertThat(c.status()).isEqualTo("PRESENT");assertThat(c.exceptions()).contains("LATE");}
    @Test void graceIsInclusive(){var c=calculate("WORKING",punch("IN",15),punch("OUT",495));assertThat(c.exceptions()).doesNotContain("LATE");}
    @Test void earlyOutIsIndependent(){var c=calculate("WORKING",punch("IN",0),punch("OUT",460));assertThat(c.status()).isEqualTo("HALF_DAY");assertThat(c.exceptions()).contains("EARLY_OUT","UNDER_HOURS");}
    @Test void holidayAndWeeklyOffWorkRetainCalendarStatus(){for(String day:List.of("HOLIDAY","WEEKLY_OFF")){var c=calculate(day,punch("IN",0),punch("OUT",480));assertThat(c.status()).isEqualTo(day);assertThat(c.exceptions()).contains("NON_WORKING_DAY_WORK");}}
    @Test void noEventsOnWorkingDayIsAbsent(){assertThat(calculate("WORKING").status()).isEqualTo("ABSENT");}
}
