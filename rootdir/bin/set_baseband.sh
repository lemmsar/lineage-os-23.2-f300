#!/vendor/bin/sh

# A vendor domain: use the vendor toybox/toolbox (strings, grep, head, setprop)
export PATH=/vendor/bin

# grep the modem partition for baseband version and set it
if strings /firmware/image/modem.b21 | grep "^M8974A-" >> /dev/null; then
    # "d800" | "d801" | "d802" | "d803" | "f300" |  "f320" | "l01f"
    setprop gsm.version.baseband `strings /firmware/image/modem.b21 | grep "^M8974A-" | head -1`
elif strings /firmware/image/modem.b18 | grep "^MPSS.DI" >> /dev/null; then
    # "ls980" | "vs980"
    setprop gsm.version.baseband `strings /firmware/image/modem.b18 | grep "^MPSS.DI" | head -1`
fi
