#ifndef SEALDICE_AUDIO_H
#define SEALDICE_AUDIO_H

#include <stdint.h>

// All buffer lengths are bytes. On success the caller owns data until sd_audio_free().
typedef struct {
    int8_t *data;
    int size;
    unsigned capacity;
} SD_Audio;

int sd_audio_decode(const int8_t *input, int size, SD_Audio *output);
int sd_audio_silk(const int8_t *pcm, int size, SD_Audio *output);
void sd_audio_error(int code, char *message, int size);
void sd_audio_free(SD_Audio *output);

#endif
