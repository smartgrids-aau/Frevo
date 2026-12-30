package frevo.core;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a public field of a component as a setting the user can change. The
 * field's initial value is the default. Supported types: int, long, double,
 * boolean, String and enums.
 *
 * <pre>
 * &#64;Param("Number of hidden neurons") public int hidden = 5;
 * </pre>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface Param {
    /** What the setting does, in one sentence. */
    String value();

    /** Smallest allowed value (numbers only). */
    double min() default Double.NEGATIVE_INFINITY;

    /** Largest allowed value (numbers only). */
    double max() default Double.POSITIVE_INFINITY;

    /**
     * Fine tuning: a setting with a measured default that most users never have to touch. Shown apart from the
     * others, so that a component's few important settings stand out.
     */
    boolean fine() default false;
}
