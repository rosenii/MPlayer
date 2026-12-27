#!/usr/bin/env python3
"""Adds bit-perfect (USB exclusive) output to mpv's ao_audiotrack. Used by publish-libmpv.sh.

New options: audiotrack-encoding (0 = off, else the android.media.AudioFormat PCM encoding to open: 2 = 16 bit,
21 = 24 bit packed, 22 = 32 bit, 4 = float), audiotrack-gain, audiotrack-ramp, audiotrack-dither and
audiotrack-buffer-ms. While on, `ao-volume` changes the gain at once and the log reports "usbopen" / "usbstats".

Usage: patch-mpv-usb.py <mpv source dir>
"""
import sys
from pathlib import Path

path = Path(sys.argv[1]) / 'audio/out/ao_audiotrack.c'
source = path.read_text()
if 'cfg_encoding' in source:
    sys.exit(0)  # already patched


def sub(old, new):
    global source
    if source.count(old) != 1:
        sys.exit(f'patch-mpv-usb: expected one match in {path} for: {old!r}')
    source = source.replace(old, new)


sub('#include "ao.h"\n', '#include <math.h>\n#include <stdatomic.h>\n\n#include "ao.h"\n')

sub('''    bool thread_terminate;
    bool thread_created;''', '''    // USB exclusive output; everything below is unused while cfg_encoding is 0.
    int cfg_encoding;
    int cfg_buffer_ms;
    float cfg_gain;
    bool cfg_ramp;
    bool cfg_dither;
    atomic_int gain_ppm; // gain in millionths, changed by ao-volume while playing
    float last_gain;
    void *out;           // the chunk converted to the device's width
    int out_frame;       // bytes per device frame; 0 = not exclusive
    uint32_t dither_seed;
    float peak;
    unsigned long long clipped, invalid, writes;
    int64_t reported;

    bool thread_terminate;
    bool thread_created;''')

sub('static int AudioTrack_write(struct ao *ao, int len)\n', r'''static double usb_uniform(struct priv *p)
{
    uint32_t x = p->dither_seed;
    x ^= x << 13;
    x ^= x >> 17;
    x ^= x << 5;
    p->dither_seed = x;
    return (x >> 8) / 16777216.0;
}

// Converts `frames` frames of p->chunk (float or s32) into p->out; returns the number of bytes.
static int usb_convert(struct ao *ao, int frames)
{
    struct priv *p = ao->priv;
    const bool is_float = ao->format == AF_FORMAT_FLOAT;
    const int channels = ao->channels.num;
    const float gain = atomic_load(&p->gain_ppm) / 1e6f;
    double g = p->cfg_ramp ? p->last_gain : gain;
    const double step = frames > 0 ? (gain - g) / frames : 0;
    p->last_gain = gain;

    const int enc = p->format;
    const double scale = enc == 2 ? 32768.0 : enc == 21 ? 8388608.0 : 2147483648.0;
    uint8_t *out = p->out;

    for (int f = 0; f < frames; f++) {
        for (int c = 0; c < channels; c++) {
            const int i = f * channels + c;
            double x = is_float ? ((const float *)p->chunk)[i]
                                : ((const int32_t *)p->chunk)[i] / 2147483648.0;
            if (!isfinite(x)) {
                p->invalid++;
                x = 0;
            }
            const double y = x * g;
            const double a = fabs(y);
            if (a > p->peak)
                p->peak = a;
            if (a > 1.0)
                p->clipped++;

            if (enc == 4) {
                const float v = MPCLAMP(y, -1.0, 1.0);
                memcpy(out, &v, 4);
                out += 4;
                continue;
            }
            double v = y * scale;
            // Dither only what would really lose bits, so untouched integer samples stay bit-exact.
            if (p->cfg_dither && v != floor(v))
                v += usb_uniform(p) - usb_uniform(p);
            v = MPCLAMP(v, -scale, scale - 1.0);
            const uint32_t q = (uint32_t)(int32_t)llrint(v);
            const int bytes = enc == 2 ? 2 : enc == 21 ? 3 : 4;
            for (int b = 0; b < bytes; b++)
                *out++ = q >> (8 * b); // little endian
        }
        g += step;
    }

    p->writes++;
    const int64_t now = mp_time_ns();
    if (now - p->reported >= MP_TIME_MS_TO_NS(500)) {
        MP_INFO(ao, "usbstats %f %llu %llu %llu\n", p->peak, p->clipped, p->invalid, p->writes);
        p->peak = 0;
        p->clipped = p->invalid = p->writes = 0;
        p->reported = now;
    }
    return out - (uint8_t *)p->out;
}

static int AudioTrack_write(struct ao *ao, int len)
''')

sub('    void *buf = p->chunk;\n', '    void *buf = p->out_frame ? p->out : p->chunk;\n')

sub('''            int ret = AudioTrack_write(ao, samples * ao->sstride);
            if (ret >= 0) {
                p->written_frames += ret / ao->sstride;''', '''            int bytes = p->out_frame ? usb_convert(ao, samples) : samples * ao->sstride;
            int ret = AudioTrack_write(ao, bytes);
            if (ret >= 0) {
                p->written_frames += ret / (p->out_frame ? p->out_frame : ao->sstride);''')

sub('    if (af_fmt_is_spdif(ao->format)) {\n        p->format', '''    const bool exclusive = p->cfg_encoding && !af_fmt_is_spdif(ao->format);
    p->out_frame = 0;
    if (exclusive) {
        // mpv hands over every bit of the song; the conversion to the device's width happens here.
        ao->format = af_fmt_is_float(ao->format) ? AF_FORMAT_FLOAT : AF_FORMAT_S32;
        p->format = p->cfg_encoding;
        atomic_store(&p->gain_ppm, lrintf(MPCLAMP(p->cfg_gain, 0.0f, 1.0f) * 1e6f));
        p->last_gain = atomic_load(&p->gain_ppm) / 1e6f;
        p->dither_seed = 0x2545F491;
    } else if (af_fmt_is_spdif(ao->format)) {
        p->format''')

# The mixer was configured for the song's rate: no capping at the output's native rate.
sub('    if (AudioTrack.getNativeOutputSampleRate) {', '    if (!exclusive && AudioTrack.getNativeOutputSampleRate) {')

sub('''    p->chunksize = p->size;
    p->chunk = talloc_size(ao, p->size);
''', '''    p->chunksize = p->size;
    if (exclusive) {
        const int bytes = p->format == 2 ? 2 : p->format == 21 ? 3 : 4;
        p->out_frame = bytes * ao->channels.num;
        const int wanted = (int64_t)p->samplerate * p->cfg_buffer_ms / 1000;
        const int frames = MPMAX(buffer_size * 2 / p->out_frame, wanted);
        p->size = frames * p->out_frame;
        p->chunksize = frames * ao->sstride;
        p->out = talloc_size(ao, p->size);
        ao->device_buffer = frames;
    }
    p->chunk = talloc_size(ao, p->chunksize);
''')

sub('jobject bbuf = (*env)->NewDirectByteBuffer(env, p->chunk, p->chunksize);',
    'jobject bbuf = (*env)->NewDirectByteBuffer(env, p->out_frame ? p->out : p->chunk, p->size);')

sub('''    p->thread_created = true;

    return 1;''', '''    p->thread_created = true;

    if (exclusive)
        MP_INFO(ao, "usbopen %d %d %d\\n", p->samplerate, p->format, ao->channels.num);

    return 1;''')

sub('#define OPT_BASE_STRUCT struct priv\n', '''static int control(struct ao *ao, enum aocontrol cmd, void *arg)
{
    struct priv *p = ao->priv;
    if (!p->out_frame)
        return CONTROL_UNKNOWN;
    if (cmd == AOCONTROL_SET_VOLUME) {
        atomic_store(&p->gain_ppm, lrintf(MPCLAMP(*(float *)arg, 0.0f, 100.0f) * 1e4f));
        return CONTROL_OK;
    }
    if (cmd == AOCONTROL_GET_VOLUME) {
        *(float *)arg = atomic_load(&p->gain_ppm) / 1e4f;
        return CONTROL_OK;
    }
    return CONTROL_UNKNOWN;
}

#define OPT_BASE_STRUCT struct priv
''')

sub('    .start     = start,\n', '    .start     = start,\n    .control   = control,\n')
sub('        .cfg_pcm_float = 1,\n', '        .cfg_pcm_float = 1,\n        .cfg_gain = 1,\n        .cfg_buffer_ms = 200,\n')
sub('        {"session-id", OPT_INT(cfg_session_id)},\n', '''        {"session-id", OPT_INT(cfg_session_id)},
        {"encoding", OPT_CHOICE(cfg_encoding, {"0", 0}, {"2", 2}, {"4", 4}, {"21", 21}, {"22", 22})},
        {"gain", OPT_FLOAT(cfg_gain), M_RANGE(0, 1)},
        {"ramp", OPT_BOOL(cfg_ramp)},
        {"dither", OPT_BOOL(cfg_dither)},
        {"buffer-ms", OPT_INT(cfg_buffer_ms), M_RANGE(50, 1000)},
''')

path.write_text(source)
