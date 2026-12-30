/* Stand-in for the Arduino core on an ATmega328P (the chip of the Arduino Uno), used by ExportTest with the
 * simulator simavr: serial output over UART0, as the real core does it. */
#include <avr/io.h>
#include <avr/pgmspace.h>
#include <avr/sleep.h>
#include <avr/interrupt.h>
#include <math.h>
#include <stdlib.h>
struct SerialStub {
    void begin(long) { UBRR0 = 103; UCSR0B = _BV(TXEN0); }
    void put(char c) { while (!(UCSR0A & _BV(UDRE0))) {} UDR0 = c; }
    void print(const char* text) { while (*text) put(*text++); }
    void println(float value, int digits) { char buffer[24]; dtostrf(value, 1, digits, buffer); print(buffer); put('\n'); }
};
static SerialStub Serial;
static void delay(int) {}
