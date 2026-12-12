package com.company.hrerp.payroll;

import java.math.BigDecimal;

/** Status is measured against the work window remaining after approved leave. */
public final class PayrollAttendance {
    private PayrollAttendance() {}
    public static BigDecimal unpaid(String status,BigDecimal approvedLeaveUnits,BigDecimal unpaidLeaveUnits) {
        if(approvedLeaveUnits.signum()<0||approvedLeaveUnits.compareTo(BigDecimal.ONE)>0||unpaidLeaveUnits.signum()<0||unpaidLeaveUnits.compareTo(approvedLeaveUnits)>0)throw new IllegalArgumentException("Conflicting approved leave units.");
        BigDecimal remaining=BigDecimal.ONE.subtract(approvedLeaveUnits);
        BigDecimal absence=switch(status){case "ABSENT" -> remaining;case "HALF_DAY" -> remaining.multiply(new BigDecimal("0.5"));case "PRESENT","HOLIDAY","WEEKLY_OFF","ON_LEAVE" -> BigDecimal.ZERO;default -> throw new IllegalArgumentException("Attendance is unresolved or outside eligible employment.");};
        return absence.add(unpaidLeaveUnits);
    }
}
