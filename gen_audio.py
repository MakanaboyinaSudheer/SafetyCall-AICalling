import wave
import struct
import math

sample_rate = 44100
duration = 12  # seconds (two full ring cycles)
frequency1 = 440.0
frequency2 = 480.0
volume = 0.5

# US Ring tone pattern: 2 seconds on, 4 seconds off
def is_ringing(t):
    cycle_time = t % 6.0
    return cycle_time < 2.0

wavef = wave.open('app/src/main/res/raw/emergency.wav', 'w')
wavef.setnchannels(1)
wavef.setsampwidth(2)
wavef.setframerate(sample_rate)

for i in range(int(sample_rate * duration)):
    t = float(i) / sample_rate
    if is_ringing(t):
        value1 = math.sin(2.0 * math.pi * frequency1 * t)
        value2 = math.sin(2.0 * math.pi * frequency2 * t)
        sample = (value1 + value2) / 2.0 * volume
    else:
        sample = 0.0
    
    # Scale to 16-bit integer
    sample_int = int(sample * 32767.0)
    data = struct.pack('<h', sample_int)
    wavef.writeframesraw(data)

wavef.close()
