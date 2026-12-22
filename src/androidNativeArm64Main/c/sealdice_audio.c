#include "sealdice_audio.h"

#include <errno.h>
#include <limits.h>
#include <stdio.h>
#include <string.h>
#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/mem.h>
#include <libswresample/swresample.h>
#include <SKP_Silk_SDK_API.h>

enum { SAMPLE_RATE = 24000, PACKET_SAMPLES = SAMPLE_RATE / 50, IO_BUFFER_SIZE = 16384 };

void sd_audio_error(int code, char *message, int size) {
    av_strerror(code, message, size);
}

void sd_audio_free(SD_Audio *output) {
    av_freep(&output->data);
    output->size = 0;
    output->capacity = 0;
}

static int append(SD_Audio *out, const void *data, size_t count) {
    if (count > (size_t)(INT_MAX - out->size)) return AVERROR(EOVERFLOW);
    void *next = av_fast_realloc(out->data, &out->capacity, out->size + count);
    if (!next) return AVERROR(ENOMEM);
    out->data = next;
    memcpy(out->data + out->size, data, count);
    out->size += count;
    return 0;
}

// The Kotlin ByteArray stays pinned for the entire call. Seek support matters for
// M4A files whose sample index is at the end and for gapless MP3 trimming.
typedef struct {
    const int8_t *bytes;
    int size;
    int position;
} Reader;

static int read_audio(void *context, uint8_t *buffer, int size) {
    Reader *r = context;
    int remaining = r->size - r->position;
    if (remaining == 0) return AVERROR_EOF;
    if (size > remaining) size = remaining;
    memcpy(buffer, r->bytes + r->position, size);
    r->position += size;
    return size;
}

static int64_t seek_audio(void *context, int64_t offset, int whence) {
    Reader *r = context;
    int base;
    switch (whence & ~AVSEEK_FORCE) {
        case AVSEEK_SIZE: return r->size;
        case SEEK_SET: base = 0; break;
        case SEEK_CUR: base = r->position; break;
        case SEEK_END: base = r->size; break;
        default: return AVERROR(EINVAL);
    }
    if (offset < -base || offset > r->size - base) return AVERROR(EINVAL);
    r->position = base + offset;
    return r->position;
}

static int convert(SwrContext *swr, AVFrame *pcm, const AVFrame *frame, SD_Audio *out) {
    av_frame_unref(pcm);
    pcm->format = AV_SAMPLE_FMT_S16;
    pcm->sample_rate = SAMPLE_RATE;
    pcm->ch_layout = (AVChannelLayout)AV_CHANNEL_LAYOUT_MONO;
    int rc = swr_convert_frame(swr, pcm, frame);
    if (rc < 0 || pcm->nb_samples == 0) return rc;
    return append(out, pcm->data[0], (size_t)pcm->nb_samples * sizeof(int16_t));
}

static int flush_samples(SwrContext *swr, AVFrame *pcm, SD_Audio *out) {
    if (!swr_is_initialized(swr)) return 0;
    int rc;
    do {
        rc = convert(swr, pcm, NULL, out);
    } while (rc == 0 && pcm->nb_samples > 0);
    return rc;
}

static int decode_packet(AVCodecContext *decoder, const AVPacket *packet,
                         SwrContext *swr, AVFrame *frame, AVFrame *pcm, SD_Audio *out) {
    int rc = avcodec_send_packet(decoder, packet);
    if (rc < 0) return rc;
    while ((rc = avcodec_receive_frame(decoder, frame)) == 0) {
        if (frame->ch_layout.order == AV_CHANNEL_ORDER_UNSPEC) {
            av_channel_layout_default(&frame->ch_layout, frame->ch_layout.nb_channels);
        }
        rc = convert(swr, pcm, frame, out);
        if (rc == AVERROR_INPUT_CHANGED) {
            // A chained stream may switch sample rate, sample format or channel layout.
            rc = flush_samples(swr, pcm, out);
            if (rc < 0) return rc;
            swr_close(swr);
            rc = convert(swr, pcm, frame, out);
        }
        if (rc < 0) return rc;
    }
    return (rc == AVERROR(EAGAIN) || rc == AVERROR_EOF) ? 0 : rc;
}

int sd_audio_decode(const int8_t *input, int size, SD_Audio *out) {
    *out = (SD_Audio){0};
    if (!input || size <= 0) return AVERROR(EINVAL);
    Reader reader = { input, size, 0 };
    uint8_t *buffer = av_malloc(IO_BUFFER_SIZE);
    if (!buffer) return AVERROR(ENOMEM);
    AVIOContext *io = avio_alloc_context(buffer, IO_BUFFER_SIZE, 0, &reader,
                                         read_audio, NULL, seek_audio);
    if (!io) {
        av_free(buffer);
        return AVERROR(ENOMEM);
    }

    AVFormatContext *format = avformat_alloc_context();
    AVCodecContext *decoder = NULL;
    AVPacket *packet = NULL;
    AVFrame *frame = NULL, *pcm = NULL;
    SwrContext *swr = NULL;
    int rc = AVERROR(ENOMEM);
    if (!format) goto done;
    format->pb = io;
    format->flags |= AVFMT_FLAG_CUSTOM_IO;
    rc = avformat_open_input(&format, NULL, NULL, NULL);
    if (rc < 0) goto done;
    rc = avformat_find_stream_info(format, NULL);
    if (rc < 0) goto done;
    const AVCodec *codec = NULL;
    rc = av_find_best_stream(format, AVMEDIA_TYPE_AUDIO, -1, -1, &codec, 0);
    if (rc < 0) goto done;
    int stream = rc;
    AVStream *audio = format->streams[stream];

    decoder = avcodec_alloc_context3(codec);
    swr = swr_alloc();
    packet = av_packet_alloc();
    frame = av_frame_alloc();
    pcm = av_frame_alloc();
    if (!decoder || !swr || !packet || !frame || !pcm) {
        rc = AVERROR(ENOMEM);
        goto done;
    }
    rc = avcodec_parameters_to_context(decoder, audio->codecpar);
    if (rc < 0) goto done;
    decoder->pkt_timebase = audio->time_base;
    decoder->thread_count = 1;
    rc = avcodec_open2(decoder, codec, NULL);
    if (rc < 0) goto done;
    while ((rc = av_read_frame(format, packet)) == 0) {
        if (packet->stream_index == stream) {
            rc = decode_packet(decoder, packet, swr, frame, pcm, out);
        }
        av_packet_unref(packet);
        if (rc < 0) goto done;
    }
    if (rc != AVERROR_EOF) goto done;
    // Both the decoder and the resampler may have delayed audio at end of stream.
    rc = decode_packet(decoder, NULL, swr, frame, pcm, out);
    if (rc == 0) rc = flush_samples(swr, pcm, out);
    if (rc == 0 && out->size == 0) rc = AVERROR_INVALIDDATA;

done:
    av_frame_free(&pcm);
    av_frame_free(&frame);
    av_packet_free(&packet);
    swr_free(&swr);
    avcodec_free_context(&decoder);
    avformat_close_input(&format);
    // The demuxer may have replaced the original allocation.
    av_freep(&io->buffer);
    avio_context_free(&io);
    if (rc < 0) sd_audio_free(out);
    return rc;
}

int sd_audio_silk(const int8_t *pcm, int size, SD_Audio *out) {
    *out = (SD_Audio){0};
    if (!pcm || size <= 0 || size % 2) return AVERROR(EINVAL);
    SKP_int32 state_size;
    if (SKP_Silk_SDK_Get_Encoder_Size(&state_size) || state_size <= 0) return AVERROR_EXTERNAL;
    void *encoder = av_mallocz(state_size);
    if (!encoder) return AVERROR(ENOMEM);
    SKP_SILK_SDK_EncControlStruct status;
    SKP_SILK_SDK_EncControlStruct control = {
        .API_sampleRate = SAMPLE_RATE, .maxInternalSampleRate = SAMPLE_RATE,
        .packetSize = PACKET_SAMPLES, .bitRate = 24000, .complexity = 2,
        .packetLossPercentage = 0, .useInBandFEC = 0, .useDTX = 0
    };
    int rc = AVERROR_EXTERNAL;
    if (SKP_Silk_SDK_InitEncoder(encoder, &status)) goto done;

    // Tencent uses a leading 0x02 and no trailing 0xffff marker.
    static const char magic[] = "\x02#!SILK_V3";
    rc = append(out, magic, sizeof(magic) - 1);
    while (rc == 0 && size > 0) {
        SKP_int16 samples[PACKET_SAMPLES] = {0};
        int count = size < (int)sizeof(samples) ? size : (int)sizeof(samples);
        memcpy(samples, pcm, count); // ARM64 Android is little-endian. Pad the last 20 ms with silence.
        pcm += count;
        size -= count;

        uint8_t packet[2 + 1250];
        SKP_int16 bytes = sizeof(packet) - 2;
        if (SKP_Silk_SDK_Encode(encoder, &control, samples, PACKET_SAMPLES,
                                packet + 2, &bytes) || bytes <= 0 || bytes > (int)sizeof(packet) - 2) {
            rc = AVERROR_EXTERNAL;
            break;
        }
        packet[0] = bytes & 255;
        packet[1] = bytes >> 8;
        rc = append(out, packet, 2 + bytes);
    }
done:
    av_free(encoder);
    if (rc < 0) sd_audio_free(out);
    return rc;
}
