
/* Appended to an exported sketch by run.sh: the mean number of processor cycles of controller_step(). */
#ifdef FIXED
typedef fx_t number_t;
#define NUMBER(x) FX(x)
#else
typedef float number_t;
#define NUMBER(x) (x)
#endif
int main() {
    static number_t in[CONTROLLER_INPUTS], out[CONTROLLER_OUTPUTS];
    const number_t samples[7] = { NUMBER(0.1f), NUMBER(-0.35f), NUMBER(0.62f), NUMBER(-0.08f), NUMBER(0.91f), NUMBER(-0.77f), NUMBER(0.27f) };
    unsigned long total = 0;
    int next = 0;
    volatile number_t sink;
    Serial.begin(9600);
    controller_reset();
    TCCR1A = 0;
    TCCR1B = _BV(CS11) | _BV(CS10); /* the timer counts every 64th cycle: up to 4 million cycles per decision */
    for (int step = 0; step < 32; step++) {
        for (int i = 0; i < CONTROLLER_INPUTS; i++)
            in[i] = samples[next++ % 7];
        uint16_t before = TCNT1;
        controller_step(in, out);
        total += (uint16_t) (TCNT1 - before);
        sink = out[0];
    }
    (void) sink;
    char buffer[16];
    ultoa(total * 2, buffer, 10); /* times 64, divided by 32 steps */
    Serial.print("cycles ");
    Serial.print(buffer);
    Serial.put('\n');
    while (!(UCSR0A & _BV(TXC0))) {}
    cli();
    sleep_cpu();
    return 0;
}
