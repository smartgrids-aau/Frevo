package frevo.core;

/** Whether a method adapts a mutation setting while a run goes on. */
public enum Adaptation {
    /** The setting stays as set. */
    OFF,
    /** Groups of offspring try different values; the group with the largest mean gain over its parents wins. */
    MEAN
}
