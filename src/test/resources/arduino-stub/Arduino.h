/* Just enough of the Arduino API to compile and run an exported sketch on a PC (used by ExportTest). */
#include <math.h>
#include <stdio.h>
struct SerialStub {
    void begin(int) {}
    void print(const char* text) { printf("%s", text); }
    void println(float value, int) { printf("%g\n", value); }
};
static SerialStub Serial;
static void delay(int) {}
