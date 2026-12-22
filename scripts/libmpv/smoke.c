/* Runtime check for the libmpv build: play a generated WAV, attach SRT / ASS / PGS subtitles, seek, reach EOF.
 * Video output, rendering and hardware decoding are NOT covered; those need a device. */
#include <mpv/client.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define CHECK(expr) do { int r_ = (expr); if (r_ < 0) { \
    fprintf(stderr, "FAIL %s: %s\n", #expr, mpv_error_string(r_)); exit(1); } } while (0)

static void write_file(const char *path, const void *data, size_t size) {
    FILE *f = fopen(path, "wb");
    if (!f || fwrite(data, 1, size, f) != size) { perror(path); exit(1); }
    fclose(f);
}

static void write_wav(const char *path) { /* 2 s, 8 kHz, mono, 16 bit silence */
    static unsigned char wav[44 + 32000];
    const unsigned char header[44] = {
        'R','I','F','F', 0x24,0x7d,0,0, 'W','A','V','E', 'f','m','t',' ', 16,0,0,0, 1,0, 1,0,
        0x40,0x1f,0,0, 0x80,0x3e,0,0, 2,0, 16,0, 'd','a','t','a', 0x00,0x7d,0,0};
    memcpy(wav, header, sizeof header);
    write_file(path, wav, sizeof wav);
}

static mpv_event *wait_for(mpv_handle *h, mpv_event_id id) {
    for (int i = 0; i < 200; i++) {
        mpv_event *e = mpv_wait_event(h, 0.1);
        if (e->event_id == id) return e;
        if (e->event_id == MPV_EVENT_END_FILE) break;
    }
    fprintf(stderr, "FAIL waiting for %s\n", mpv_event_name(id));
    exit(1);
}

int main(int argc, char **argv) {
    const char *dir = argc > 1 ? argv[1] : ".";
    char wav[1024], srt[1024], ass[1024], sup[1024];
    snprintf(wav, sizeof wav, "%s/smoke.wav", dir);
    snprintf(srt, sizeof srt, "%s/smoke.srt", dir);
    snprintf(ass, sizeof ass, "%s/smoke.ass", dir);
    snprintf(sup, sizeof sup, "%s/smoke.sup", dir);

    write_wav(wav);
    const char *srt_text = "1\n00:00:00,000 --> 00:00:01,000\nhello\n";
    write_file(srt, srt_text, strlen(srt_text));
    const char *ass_text =
        "[Script Info]\nScriptType: v4.00+\n\n[V4+ Styles]\nFormat: Name, Fontname, Fontsize\n"
        "Style: Default,Arial,20\n\n[Events]\nFormat: Layer, Start, End, Style, Text\n"
        "Dialogue: 0,0:00:00.00,0:00:01.00,Default,hello\n";
    write_file(ass, ass_text, strlen(ass_text));
    /* Minimal PGS stream: show a 2x1 bitmap at 0 s, clear it at 1 s. */
    const unsigned char pgs[] = {
        0x50, 0x47, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x16, 0x00,
        0x13, 0x07, 0x80, 0x04, 0x38, 0x10, 0x00, 0x00, 0x80, 0x00, 0x00, 0x01,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x64, 0x00, 0x64, 0x50, 0x47, 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x17, 0x00, 0x0a, 0x01, 0x00, 0x00,
        0x64, 0x00, 0x64, 0x00, 0x02, 0x00, 0x01, 0x50, 0x47, 0x00, 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x14, 0x00, 0x07, 0x00, 0x00, 0x01, 0xeb,
        0x80, 0x80, 0xff, 0x50, 0x47, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x00, 0x15, 0x00, 0x0f, 0x00, 0x00, 0x00, 0xc0, 0x00, 0x00, 0x08, 0x00,
        0x02, 0x00, 0x01, 0x01, 0x01, 0x00, 0x00, 0x50, 0x47, 0x00, 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x80, 0x00, 0x00, 0x50, 0x47, 0x00, 0x01,
        0x5f, 0x90, 0x00, 0x00, 0x00, 0x00, 0x16, 0x00, 0x0b, 0x07, 0x80, 0x04,
        0x38, 0x10, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x50, 0x47, 0x00, 0x01,
        0x5f, 0x90, 0x00, 0x00, 0x00, 0x00, 0x17, 0x00, 0x0a, 0x01, 0x00, 0x00,
        0x64, 0x00, 0x64, 0x00, 0x02, 0x00, 0x01, 0x50, 0x47, 0x00, 0x01, 0x5f,
        0x90, 0x00, 0x00, 0x00, 0x00, 0x80, 0x00, 0x00};
    write_file(sup, pgs, sizeof pgs);

    mpv_handle *h = mpv_create();
    if (!h) { fprintf(stderr, "FAIL mpv_create\n"); return 1; }
    CHECK(mpv_set_option_string(h, "vo", "null"));
    CHECK(mpv_set_option_string(h, "ao", "null"));
    CHECK(mpv_set_option_string(h, "sub-auto", "no")); /* only the explicit sub-add calls below */
#ifdef __APPLE__
    /* Only accepted when the MoltenVK context and VideoToolbox support were compiled in. */
    CHECK(mpv_set_option_string(h, "gpu-context", "moltenvk"));
    CHECK(mpv_set_option_string(h, "hwdec", "videotoolbox"));
#endif
    CHECK(mpv_initialize(h));

    const char *load[] = {"loadfile", wav, NULL};
    CHECK(mpv_command(h, load));
    wait_for(h, MPV_EVENT_FILE_LOADED);

    const char *subs[] = {srt, ass, sup};
    for (int i = 0; i < 3; i++) {
        const char *add[] = {"sub-add", subs[i], NULL};
        CHECK(mpv_command(h, add));
    }
    int64_t tracks = 0;
    CHECK(mpv_get_property(h, "track-list/count", MPV_FORMAT_INT64, &tracks));
    if (tracks != 4) { fprintf(stderr, "FAIL expected 4 tracks, got %lld\n", (long long)tracks); return 1; }
    for (int i = 0; i < 4; i++) {
        char name[64];
        snprintf(name, sizeof name, "track-list/%d/codec", i);
        char *codec = mpv_get_property_string(h, name);
        printf("track %d: %s\n", i, codec ? codec : "?");
        mpv_free(codec);
    }

    const char *seek[] = {"seek", "1", "absolute", NULL};
    CHECK(mpv_command(h, seek));
    mpv_event_end_file *end = wait_for(h, MPV_EVENT_END_FILE)->data;
    if (end->reason != MPV_END_FILE_REASON_EOF) { fprintf(stderr, "FAIL did not reach EOF\n"); return 1; }

    mpv_terminate_destroy(h);
    puts("PASS");
    return 0;
}
