package com.gamma.spool.api.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Annotation to indicate that an abstract method should be implemented with a synchronized block
 * on a specified field.
 * <p>
 * The annotation value should be in the format:
 * {@code "Lowner/class;fieldName:Lfield/descriptor;"}
 * <p>
 * Example:
 *
 * <pre>
 * {@code
 * &#64;Synchronize(on = "Lsome/class;someField:Ljava/util/List;")
 * public abstract void targetMethod();
 * }
 *
 * </pre>
 *
 * This will be transformed to:
 *
 * <pre>
 * {@code
 * public void targetMethod() {
 *   synchronized (someClass.someField) {
 *     // original method contents
 *   }
 * }
 * }
 * </pre>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Synchronize {

    /**
     * The field to synchronize on, in the format "Lowner/class;fieldName:Lfield/descriptor;".
     *
     * @return the field descriptor
     */
    String[] on() default {};

    /**
     * For locks which aren't a monitor: the name of a method in the same mixin which takes the lock. It needs to have
     * the
     * same parameters as the annotated method, and return the {@link java.util.concurrent.locks.Lock} to unlock
     * afterwards (also if an exception is thrown), or null if there is nothing to unlock. Give it a unique name.
     * <p>
     * This does the same as wrapping the method, but without allocating anything.
     *
     * @return the method name
     */
    String lock() default "";
}
