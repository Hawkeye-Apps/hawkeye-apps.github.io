# Fake ELM327 v1.5 clone + Nissan petrol ECU (KWP2000), modelled on the first car test (9 Nov 2026).
#  - replies take ~ATST timeout + 80 ms unless the "1 response" digit is added (then ~60 ms)
#  - 1A81 answers 5A 31 57 4C 30 30 43 ("1WL00C"), 3100 answers routines 3 and 6, 221305 IAVL complete
#  - 113E answers late (1.7 s) once
import socket, threading, time, random, sys
PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 35000
SUP = {'1201':'0061','1101':'7D','1102':'10','121A':'012C','1103':'B2','1106':'53','110A':'4E','1117':'1F','1209':'0246',
       '1206':'012A','1207':'0119','120F':'0076','1210':'0074','120D':'00BD','120E':'00C8','1123':'62','1124':'64',
       '1118':'57','1119':'0B','111A':'1C','111B':'1D','1135':'81','1163':'80','111F':'00','1114':'00','1111':'00',
       '1107':'5C','110C':'C8','1125':'5E','1126':'62','113E':'1D','114A':'00','1141':'10'}
REFUSE = {'115F','1161','1225','1226'}
def handle(c):
    echo = True; buf = b''; header = '8110FC'; inited = False; atst = 0x32; late_done = False
    def say(s): c.sendall((s + '\r\r>').encode())
    while True:
        d = c.recv(256)
        if not d: return
        buf += d
        while b'\r' in buf:
            line, buf = buf.split(b'\r', 1)
            cmd = line.decode().strip().upper().replace(' ', '')
            pre = (line.decode() + '\r') if echo else ''
            time.sleep(0.02)
            if cmd == 'ATZ': echo = True; inited = False; atst = 0x32; c.sendall((pre + '\r\rELM327 v1.5\r\r>').encode()); continue
            if cmd == 'ATE0': echo = False; c.sendall(b'ATE0\rOK\r\r>'); continue
            if cmd == 'ATI': say(pre + 'ELM327 v1.5'); continue
            if cmd == 'AT@1': say(pre + 'OBDII to RS232 Interpreter'); continue
            if cmd == 'ATRV': say(pre + '14.1V'); continue
            if cmd.startswith('ATST'): atst = int(cmd[4:], 16); say(pre + 'OK'); continue
            if cmd.startswith('ATSH'): header = cmd[4:]; say(pre + 'OK'); continue
            if cmd == 'ATFI':
                time.sleep(0.5)
                if header == '8110FC': inited = True; say(pre + 'BUS INIT: OK')
                else: say(pre + 'BUS INIT: ...ERROR')
                continue
            if cmd == 'ATDP': say(pre + 'ISO 14230-4 (KWP FAST)'); continue
            if cmd.startswith('AT'): say(pre + 'OK'); continue
            if cmd.startswith('ST'): say(pre + '?'); continue
            if not inited: say(pre + 'BUS INIT: ...ERROR'); continue
            dig = len(cmd) % 2 == 1
            if dig: cmd = cmd[:-1]
            wait = 0.06 if dig else (atst * 4 + 80) / 1000.0
            if atst < 0x14 and not dig: wait = 0.12; 
            if atst <= 0x0A and not dig: say(pre + 'NO DATA'); continue   # too short: ECU answer missed
            time.sleep(wait)
            if cmd.startswith('2213') and len(cmd) >= 6 and cmd[2:6] in ('1301','1302','1303','1304','1306','1307','1308','1309','130A','130B','130D','1310'):
                say(pre + '62' + cmd[2:6] + {'1304':'88','1302':'05','130B':'2F','1303':'A0'}.get(cmd[2:6], '00')); continue
            if cmd == '1A81': say(pre + '5A31574C303043'); continue
            if cmd == '3100': say(pre + '7100BE000000'); continue
            if cmd == '3E': say(pre + '7E'); continue
            if cmd == '3103FFFF': say(pre + '7103'); continue
            if cmd == '3203':
                say(pre + '7F3278'); time.sleep(2.0); c.sendall(b'7203\r\r>'); continue
            if cmd == '3303': say(pre + '730300'); continue
            if cmd.startswith('22') and len(cmd) >= 6:
                i = cmd[2:6]
                if i == '1305': say(pre + '62130540'); continue
                if i in SUP:
                    v = SUP[i]
                    if i == '1201': v = '%04X' % (56 + random.randint(-3, 3))
                    if i == '113E' and not late_done:
                        late_done = True; time.sleep(1.7)
                    say(pre + '62' + i + v); continue
                if i in REFUSE: say(pre + '7F2212'); continue
                say(pre + '7F2212'); continue
            say(pre + '?')
s = socket.socket(); s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
s.bind(('127.0.0.1', PORT)); s.listen(2); print('fake ELM on', PORT, flush=True)
while True:
    c, a = s.accept(); threading.Thread(target=handle, args=(c,), daemon=True).start()
