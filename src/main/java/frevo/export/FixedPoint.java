package frevo.export;

/**
 * Fixed-point arithmetic for processors without a floating-point unit: a number is a 32-bit integer that stands
 * for the number times 65536 (16 bits before and 16 after the point, "Q16.16"; range -32768 to 32767.99998,
 * resolution 0.000015).
 *
 * <p>These functions are the definition. The simulator of the export uses them, and the C code generated for
 * {@code c-fixed} and {@code arduino-fixed} contains the same operations written in C ({@link #C_HELPERS}),
 * so the self test on the target can be bit-exact: it must reproduce the simulator's integers, not just come
 * close.
 */
public final class FixedPoint {

    private FixedPoint() {
    }

    public static final int FRACTION = 16;
    public static final int ONE = 1 << FRACTION;

    /** The fixed-point number nearest to a real one, saturating at the ends of the range. */
    public static int raw(double value) {
        double scaled = value * ONE;
        if (scaled >= Integer.MAX_VALUE)
            return Integer.MAX_VALUE;
        if (scaled <= Integer.MIN_VALUE)
            return Integer.MIN_VALUE;
        return (int) (scaled < 0 ? scaled - 0.5 : scaled + 0.5);
    }

    public static double toDouble(int raw) {
        return raw / (double) ONE;
    }

    /** a + b; a sum beyond the range stays at the end of the range, as in signal processors. */
    public static int add(int a, int b) {
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, (long) a + b));
    }

    public static int sub(int a, int b) {
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, (long) a - b));
    }

    public static int mul(int a, int b) {
        return (int) (((long) a * b) >> FRACTION);
    }

    /** a / b; a division by zero saturates. */
    public static int div(int a, int b) {
        if (b == 0)
            return a >= 0 ? Integer.MAX_VALUE : Integer.MIN_VALUE;
        long q = ((long) a << FRACTION) / b;
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, q));
    }

    /**
     * e to the power of x. Splits x * log2(e) into a whole number, which becomes a shift, and a fraction, for which
     * a polynomial gives 2 to the fraction (relative error below 0.00005). Saturates above about 10.39 (the largest
     * number there is) and gives 0 below -11.09, where the result is smaller than the resolution.
     */
    public static int exp(int x) {
        if (x >= 681000)
            return Integer.MAX_VALUE;
        if (x <= -726800)
            return 0;
        long t = (long) x * 94548; // x * log2(e), with 32 bits after the point
        int y = (int) (t >> FRACTION); // with 16 bits after the point
        int n = y >> FRACTION; // the whole part, rounded down
        long f = y & 0xFFFF; // the fraction
        long p = 10; // 2^f = 1 + f (c1 + f (c2 + f (c3 + f (c4 + f (c5 + f c6)))))
        p = 87 + ((p * f) >> FRACTION);
        p = 630 + ((p * f) >> FRACTION);
        p = 3638 + ((p * f) >> FRACTION);
        p = 15743 + ((p * f) >> FRACTION);
        p = 45426 + ((p * f) >> FRACTION);
        p = ONE + ((p * f) >> FRACTION);
        long r = n >= 0 ? p << n : p >> -n;
        return (int) Math.min(Integer.MAX_VALUE, r);
    }

    /** The hyperbolic tangent, through exp. */
    public static int tanh(int x) {
        if (x >= 6 * ONE)
            return ONE;
        if (x <= -6 * ONE)
            return -ONE;
        long e = exp(x * 2);
        return (int) (((e - ONE) << FRACTION) / (e + ONE));
    }

    /**
     * The same operations in C, placed at the top of every generated fixed-point file. Same results to the last bit,
     * but calculated without 64-bit numbers, which an 8-bit processor handles more slowly than floating point:
     * products are put together from 16-bit halves, overflow of a sum is seen from the signs, and 1 / b (all a
     * logistic neuron needs) is a 32-bit division. ExportTest compares them with the functions above;
     * experiments/avr-speed measures them on an ATmega328P.
     */
    public static final String C_HELPERS = """
            typedef int32_t fx_t;                       /* Q16.16: the number times 65536 */
            #define FX(x) ((fx_t) ((x) * 65536.0 + ((x) < 0 ? -0.5 : 0.5)))   /* a constant, e.g. FX(0.25) */
            #define FX_TO_FLOAT(x) ((x) / 65536.0f)
            #define FX_MAX 2147483647L
            #define FX_MIN (-2147483647L - 1)

            static inline fx_t fx_add(fx_t a, fx_t b) {   /* stays at the end of the range on overflow */
                fx_t s = (fx_t) ((uint32_t) a + (uint32_t) b);
                if (((a ^ s) & (b ^ s)) < 0) return a < 0 ? FX_MIN : FX_MAX;
                return s;
            }
            static inline fx_t fx_sub(fx_t a, fx_t b) {
                fx_t s = (fx_t) ((uint32_t) a - (uint32_t) b);
                if (((a ^ b) & (a ^ s)) < 0) return a < 0 ? FX_MIN : FX_MAX;
                return s;
            }
            static inline fx_t fx_mul(fx_t a, fx_t b) {   /* (a * b) >> 16, from the 16-bit halves of a and b */
                int16_t ah = (int16_t) (a >> 16), bh = (int16_t) (b >> 16);
                uint16_t al = (uint16_t) a, bl = (uint16_t) b;
                uint32_t high = (uint32_t) (uint16_t) ((unsigned) ah * (unsigned) bh) << 16;
                return (fx_t) (high + (uint32_t) ((int32_t) ah * bl) + (uint32_t) ((int32_t) bh * al)
                    + (((uint32_t) al * bl) >> 16));
            }
            static inline fx_t fx_div(fx_t a, fx_t b) {
                if (b == 0) return a >= 0 ? FX_MAX : FX_MIN;
                if (a == 65536 && b > 2) {                /* 1 / b: 2^32 / b in 32 bits */
                    uint32_t d = (uint32_t) b, n = 0xFFFFFFFFUL, q = n / d;
                    return (fx_t) (n - q * d == d - 1 ? q + 1 : q);
                }
                int64_t q = ((int64_t) a * 65536) / b;
                return q > FX_MAX ? FX_MAX : q < FX_MIN ? FX_MIN : (fx_t) q;
            }
            static inline fx_t fx_abs(fx_t a) { return a < 0 ? -a : a; }
            static inline fx_t fx_min(fx_t a, fx_t b) { return a < b ? a : b; }
            static inline fx_t fx_max(fx_t a, fx_t b) { return a > b ? a : b; }
            static inline fx_t fx_exp(fx_t x) {           /* 2^(x log2 e) = 2^whole part * polynomial(fraction) */
                if (x >= 681000) return FX_MAX;
                if (x <= -726800) return 0;
                fx_t y = fx_mul(x, 94548);
                int n = (int) (y >> 16);
                uint16_t f = (uint16_t) y, p = 10;
                p = (uint16_t) (87 + (((uint32_t) p * f) >> 16));
                p = (uint16_t) (630 + (((uint32_t) p * f) >> 16));
                p = (uint16_t) (3638 + (((uint32_t) p * f) >> 16));
                p = (uint16_t) (15743 + (((uint32_t) p * f) >> 16));
                p = (uint16_t) (45426 + (((uint32_t) p * f) >> 16));
                uint32_t r = 65536UL + (((uint32_t) p * f) >> 16);
                return (fx_t) (n >= 0 ? r << n : r >> -n);
            }
            static inline fx_t fx_tanh(fx_t x) {
                if (x >= 6 * 65536L) return 65536;
                if (x <= -6 * 65536L) return -65536;
                int64_t e = fx_exp(x * 2);
                return (fx_t) (((e - 65536) * 65536) / (e + 65536));
            }
            """;
}
