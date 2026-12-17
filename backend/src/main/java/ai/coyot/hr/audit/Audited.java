package ai.coyot.hr.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a company's business record type. Every create, change and delete of it is written to the audit log
 * automatically, in the same transaction.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface Audited {

    /** The name shown in the log, for example "Department". */
    String value();

    /** Fields never written to the log (for example sensitive values). Changes to them are still noted. */
    String[] hide() default {};
}
