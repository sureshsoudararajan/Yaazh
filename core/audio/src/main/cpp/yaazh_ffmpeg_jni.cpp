#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

#define LOG_TAG "YaazhFFmpeg"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

#if YAAZH_HAS_FFMPEG
extern "C" {
#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/channel_layout.h>
#include <libavutil/dict.h>
#include <libavutil/error.h>
#include <libavutil/mathematics.h>
#include <libavutil/opt.h>
#include <libavutil/samplefmt.h>
#include <libswresample/swresample.h>
}

namespace {

constexpr int kIoBufferSize = 32 * 1024;
constexpr int kMaxConsecutiveErrors = 64;
constexpr int kMaxAttachedPicBytes = 24 * 1024 * 1024;

JavaVM *gJvm = nullptr;

JNIEnv *getJniEnv(bool *didAttach) {
    *didAttach = false;
    if (!gJvm) return nullptr;
    JNIEnv *env = nullptr;
    jint res = gJvm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6);
    if (res == JNI_EDETACHED) {
        if (gJvm->AttachCurrentThread(&env, nullptr) == JNI_OK) {
            *didAttach = true;
            return env;
        }
        return nullptr;
    }
    return (res == JNI_OK) ? env : nullptr;
}

void detachIfNeeded(bool didAttach) {
    if (didAttach && gJvm) {
        gJvm->DetachCurrentThread();
    }
}

struct FfmpegSession {
    AVFormatContext *fmtCtx = nullptr;
    AVCodecContext *codecCtx = nullptr;
    AVIOContext *avioCtx = nullptr;
    SwrContext *swrCtx = nullptr;
    AVPacket *packet = nullptr;
    AVFrame *frame = nullptr;

    jobject bridgeGlobalRef = nullptr;
    jmethodID readMethod = nullptr;
    jmethodID seekMethod = nullptr;
    jbyteArray transferArray = nullptr;

    int audioStreamIndex = -1;
    int outputSampleRate = 44100;
    int outputChannels = 2;
    AVSampleFormat outputSampleFmt = AV_SAMPLE_FMT_S16;
    int bytesPerSample = 2;

    std::vector<uint8_t> pcmResidual;
    size_t pcmResidualOffset = 0;
    bool eofReached = false;
    int consecutiveErrors = 0;
};

int avioReadPacket(void *opaque, uint8_t *buf, int bufSize) {
    auto *session = static_cast<FfmpegSession *>(opaque);
    if (!session || !session->bridgeGlobalRef || bufSize <= 0) {
        return AVERROR_EOF;
    }
    bool attached = false;
    JNIEnv *env = getJniEnv(&attached);
    if (!env) return AVERROR(EIO);

    int chunk = std::min(bufSize, kIoBufferSize);
    jint read = env->CallIntMethod(session->bridgeGlobalRef, session->readMethod, session->transferArray, chunk);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        detachIfNeeded(attached);
        return AVERROR(EIO);
    }
    if (read <= -2) {
        detachIfNeeded(attached);
        return AVERROR(EIO);
    }
    if (read <= 0) {
        detachIfNeeded(attached);
        return AVERROR_EOF;
    }
    int safeRead = std::min<int>(read, chunk);
    env->GetByteArrayRegion(session->transferArray, 0, safeRead, reinterpret_cast<jbyte *>(buf));
    detachIfNeeded(attached);
    return safeRead;
}

int64_t avioSeek(void *opaque, int64_t offset, int whence) {
    auto *session = static_cast<FfmpegSession *>(opaque);
    if (!session || !session->bridgeGlobalRef) {
        return -1;
    }
    bool attached = false;
    JNIEnv *env = getJniEnv(&attached);
    if (!env) return -1;

    jlong result = env->CallLongMethod(session->bridgeGlobalRef, session->seekMethod, static_cast<jlong>(offset), static_cast<jint>(whence));
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        detachIfNeeded(attached);
        return -1;
    }
    detachIfNeeded(attached);
    return static_cast<int64_t>(result);
}

void destroySession(JNIEnv *env, FfmpegSession *session) {
    if (!session) return;
    if (session->packet) av_packet_free(&session->packet);
    if (session->frame) av_frame_free(&session->frame);
    if (session->swrCtx) swr_free(&session->swrCtx);
    if (session->codecCtx) avcodec_free_context(&session->codecCtx);
    if (session->fmtCtx) avformat_close_input(&session->fmtCtx);
    if (session->avioCtx) {
        av_freep(&session->avioCtx->buffer);
        avio_context_free(&session->avioCtx);
    }
    if (env) {
        if (session->transferArray) env->DeleteGlobalRef(session->transferArray);
        if (session->bridgeGlobalRef) env->DeleteGlobalRef(session->bridgeGlobalRef);
    }
    delete session;
}

jstring safeJString(JNIEnv *env, const std::string &s) {
    if (s.empty()) return env->NewStringUTF("");
    std::vector<jchar> utf16;
    utf16.reserve(s.size());
    size_t i = 0;
    const size_t n = s.size();
    while (i < n) {
        unsigned char c = static_cast<unsigned char>(s[i]);
        if (c == 0) {
            break;
        } else if (c < 0x80) {
            utf16.push_back(static_cast<jchar>(c));
            ++i;
        } else if ((c & 0xE0) == 0xC0 && i + 1 < n) {
            unsigned char b1 = static_cast<unsigned char>(s[i + 1]);
            if ((b1 & 0xC0) == 0x80 && c >= 0xC2) {
                uint32_t cp = ((c & 0x1Fu) << 6) | (b1 & 0x3Fu);
                utf16.push_back(static_cast<jchar>(cp));
                i += 2;
            } else {
                utf16.push_back(0xFFFD);
                ++i;
            }
        } else if ((c & 0xF0) == 0xE0 && i + 2 < n) {
            unsigned char b1 = static_cast<unsigned char>(s[i + 1]);
            unsigned char b2 = static_cast<unsigned char>(s[i + 2]);
            if ((b1 & 0xC0) == 0x80 && (b2 & 0xC0) == 0x80) {
                uint32_t cp = ((c & 0x0Fu) << 12) | ((b1 & 0x3Fu) << 6) | (b2 & 0x3Fu);
                if (cp >= 0x800 && !(cp >= 0xD800 && cp <= 0xDFFF)) {
                    utf16.push_back(static_cast<jchar>(cp));
                } else {
                    utf16.push_back(0xFFFD);
                }
                i += 3;
            } else {
                utf16.push_back(0xFFFD);
                ++i;
            }
        } else if ((c & 0xF8) == 0xF0 && i + 3 < n) {
            unsigned char b1 = static_cast<unsigned char>(s[i + 1]);
            unsigned char b2 = static_cast<unsigned char>(s[i + 2]);
            unsigned char b3 = static_cast<unsigned char>(s[i + 3]);
            if ((b1 & 0xC0) == 0x80 && (b2 & 0xC0) == 0x80 && (b3 & 0xC0) == 0x80) {
                uint32_t cp = ((c & 0x07u) << 18) | ((b1 & 0x3Fu) << 12) | ((b2 & 0x3Fu) << 6) | (b3 & 0x3Fu);
                if (cp >= 0x10000 && cp <= 0x10FFFF) {
                    cp -= 0x10000;
                    utf16.push_back(static_cast<jchar>(0xD800 + (cp >> 10)));
                    utf16.push_back(static_cast<jchar>(0xDC00 + (cp & 0x3FF)));
                } else {
                    utf16.push_back(0xFFFD);
                }
                i += 4;
            } else {
                utf16.push_back(0xFFFD);
                ++i;
            }
        } else {
            utf16.push_back(0xFFFD);
            ++i;
        }
    }
    if (utf16.empty()) return env->NewStringUTF("");
    return env->NewString(utf16.data(), static_cast<jsize>(utf16.size()));
}

std::string lookupDict(AVDictionary *dict1, AVDictionary *dict2, const char *key) {
    AVDictionaryEntry *entry = nullptr;
    if (dict1) entry = av_dict_get(dict1, key, nullptr, 0);
    if (!entry && dict2) entry = av_dict_get(dict2, key, nullptr, 0);
    return (entry && entry->value) ? std::string(entry->value) : std::string();
}

FfmpegSession *openInternal(JNIEnv *env, jobject bridge, jboolean preferFloatPcm, std::string *outError) {
    auto *session = new FfmpegSession();
    jclass bridgeCls = env->GetObjectClass(bridge);
    session->readMethod = env->GetMethodID(bridgeCls, "readBytes", "([BI)I");
    session->seekMethod = env->GetMethodID(bridgeCls, "seekTo", "(JI)J");
    if (!session->readMethod || !session->seekMethod) {
        *outError = "Missing JNI callback methods on FfmpegStreamBridge";
        destroySession(env, session);
        return nullptr;
    }

    session->bridgeGlobalRef = env->NewGlobalRef(bridge);
    if (!session->bridgeGlobalRef) {
        *outError = "Out of memory creating JNI bridge reference";
        destroySession(env, session);
        return nullptr;
    }
    jbyteArray localArr = env->NewByteArray(kIoBufferSize);
    if (env->ExceptionCheck() || !localArr) {
        if (env->ExceptionCheck()) env->ExceptionClear();
        *outError = "Out of memory allocating JNI transfer buffer";
        destroySession(env, session);
        return nullptr;
    }
    session->transferArray = static_cast<jbyteArray>(env->NewGlobalRef(localArr));
    env->DeleteLocalRef(localArr);
    if (!session->transferArray) {
        *outError = "Out of memory creating JNI transfer buffer reference";
        destroySession(env, session);
        return nullptr;
    }

    auto *ioBuffer = static_cast<uint8_t *>(av_malloc(kIoBufferSize));
    if (!ioBuffer) {
        *outError = "Out of memory allocating AVIO buffer";
        destroySession(env, session);
        return nullptr;
    }

    session->avioCtx = avio_alloc_context(
        ioBuffer, kIoBufferSize, 0, session, &avioReadPacket, nullptr, &avioSeek
    );
    if (!session->avioCtx) {
        av_free(ioBuffer);
        *outError = "Failed to allocate AVIOContext";
        destroySession(env, session);
        return nullptr;
    }

    session->fmtCtx = avformat_alloc_context();
    if (!session->fmtCtx) {
        *outError = "Out of memory allocating AVFormatContext";
        destroySession(env, session);
        return nullptr;
    }
    session->fmtCtx->pb = session->avioCtx;
    session->fmtCtx->flags |= AVFMT_FLAG_CUSTOM_IO;

    int ret = avformat_open_input(&session->fmtCtx, nullptr, nullptr, nullptr);
    if (ret < 0) {
        char errBuf[128] = {0};
        av_strerror(ret, errBuf, sizeof(errBuf));
        *outError = std::string("Unable to open container: ") + errBuf;
        destroySession(env, session);
        return nullptr;
    }

    ret = avformat_find_stream_info(session->fmtCtx, nullptr);
    if (ret < 0) {
        *outError = "Failed to inspect audio stream headers";
        destroySession(env, session);
        return nullptr;
    }

    const AVCodec *codec = nullptr;
    int streamIdx = av_find_best_stream(session->fmtCtx, AVMEDIA_TYPE_AUDIO, -1, -1, &codec, 0);
    if (streamIdx < 0 || !codec) {
        *outError = "No supported audio stream found in file";
        destroySession(env, session);
        return nullptr;
    }

    session->audioStreamIndex = streamIdx;
    AVStream *stream = session->fmtCtx->streams[streamIdx];
    session->codecCtx = avcodec_alloc_context3(codec);
    if (!session->codecCtx) {
        *outError = "Failed to allocate codec context";
        destroySession(env, session);
        return nullptr;
    }

    if (avcodec_parameters_to_context(session->codecCtx, stream->codecpar) < 0) {
        *outError = "Failed to read audio codec parameters";
        destroySession(env, session);
        return nullptr;
    }

    ret = avcodec_open2(session->codecCtx, codec, nullptr);
    if (ret < 0) {
        char errBuf[128] = {0};
        av_strerror(ret, errBuf, sizeof(errBuf));
        *outError = std::string("Unsupported or failed audio decoder: ") + errBuf;
        destroySession(env, session);
        return nullptr;
    }

    session->outputSampleRate = (session->codecCtx->sample_rate > 0) ? session->codecCtx->sample_rate : 44100;
    int ch = session->codecCtx->ch_layout.nb_channels;
    session->outputChannels = (ch > 0 && ch <= 8) ? ch : 2;

    int rawBits = av_get_bytes_per_sample(session->codecCtx->sample_fmt) * 8;
    bool useFloat = (preferFloatPcm == JNI_TRUE) && (rawBits > 16 || session->codecCtx->sample_fmt == AV_SAMPLE_FMT_FLT || session->codecCtx->sample_fmt == AV_SAMPLE_FMT_FLTP);
    session->outputSampleFmt = useFloat ? AV_SAMPLE_FMT_FLT : AV_SAMPLE_FMT_S16;
    session->bytesPerSample = useFloat ? 4 : 2;

    AVChannelLayout outLayout;
    av_channel_layout_default(&outLayout, session->outputChannels);

    AVChannelLayout inLayout;
    if (session->codecCtx->ch_layout.nb_channels > 0) {
        av_channel_layout_copy(&inLayout, &session->codecCtx->ch_layout);
    } else {
        av_channel_layout_default(&inLayout, session->outputChannels);
    }

    ret = swr_alloc_set_opts2(
        &session->swrCtx,
        &outLayout,
        session->outputSampleFmt,
        session->outputSampleRate,
        &inLayout,
        session->codecCtx->sample_fmt,
        session->outputSampleRate,
        0,
        nullptr
    );
    av_channel_layout_uninit(&outLayout);
    av_channel_layout_uninit(&inLayout);

    if (ret < 0 || !session->swrCtx || swr_init(session->swrCtx) < 0) {
        *outError = "Failed to initialize audio resampler";
        destroySession(env, session);
        return nullptr;
    }

    session->packet = av_packet_alloc();
    session->frame = av_frame_alloc();
    return session;
}

} // namespace
#endif // YAAZH_HAS_FFMPEG

extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *) {
#if YAAZH_HAS_FFMPEG
    gJvm = vm;
#endif
    return JNI_VERSION_1_6;
}

JNIEXPORT jboolean JNICALL
Java_com_sureshsoudararajan_yaazh_core_audio_ffmpeg_FfmpegNativeBridge_nativeIsFfmpegCompiled(JNIEnv *, jobject) {
#if YAAZH_HAS_FFMPEG
    return JNI_TRUE;
#else
    return JNI_FALSE;
#endif
}

JNIEXPORT jstring JNICALL
Java_com_sureshsoudararajan_yaazh_core_audio_ffmpeg_FfmpegNativeBridge_nativeGetVersion(JNIEnv *env, jobject) {
#if YAAZH_HAS_FFMPEG
    return env->NewStringUTF(av_version_info());
#else
    return env->NewStringUTF("not-linked");
#endif
}

JNIEXPORT jobjectArray JNICALL
Java_com_sureshsoudararajan_yaazh_core_audio_ffmpeg_FfmpegNativeBridge_nativeGetSupportedDecoders(JNIEnv *env, jobject) {
    jclass strCls = env->FindClass("java/lang/String");
#if YAAZH_HAS_FFMPEG
    std::vector<std::string> names;
    void *opaque = nullptr;
    const AVCodec *codec = nullptr;
    while ((codec = av_codec_iterate(&opaque)) != nullptr) {
        if (av_codec_is_decoder(codec) && codec->type == AVMEDIA_TYPE_AUDIO && codec->name) {
            names.emplace_back(codec->name);
        }
    }
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(names.size()), strCls, nullptr);
    for (size_t i = 0; i < names.size(); ++i) {
        jstring s = env->NewStringUTF(names[i].c_str());
        env->SetObjectArrayElement(arr, static_cast<jsize>(i), s);
        env->DeleteLocalRef(s);
    }
    return arr;
#else
    return env->NewObjectArray(0, strCls, nullptr);
#endif
}

JNIEXPORT jobject JNICALL
Java_com_sureshsoudararajan_yaazh_core_audio_ffmpeg_FfmpegNativeBridge_nativeOpenSession(
    JNIEnv *env, jobject, jobject bridge, jboolean preferFloatPcm
) {
#if YAAZH_HAS_FFMPEG
    std::string error;
    FfmpegSession *session = openInternal(env, bridge, preferFloatPcm, &error);
    jclass infoCls = env->FindClass("com/sureshsoudararajan/yaazh/core/audio/ffmpeg/FfmpegOpenResult");
    if (!infoCls) {
        if (session) destroySession(env, session);
        return nullptr;
    }
    jmethodID ctor = env->GetMethodID(
        infoCls,
        "<init>",
        "(JIIIJILjava/lang/String;ZLjava/lang/String;)V"
    );
    if (!ctor) {
        if (session) destroySession(env, session);
        return nullptr;
    }
    if (!session) {
        jstring emptyCodec = safeJString(env, "");
        jstring errStr = safeJString(env, error);
        return env->NewObject(infoCls, ctor, 0L, 0, 0, 0, 0L, 0, emptyCodec, JNI_FALSE, errStr);
    }

    int64_t durationMs = 0;
    if (session->fmtCtx->duration != AV_NOPTS_VALUE && session->fmtCtx->duration > 0) {
        durationMs = (session->fmtCtx->duration * 1000LL) / AV_TIME_BASE;
    }
    int bitrateKbps = static_cast<int>(session->codecCtx->bit_rate > 0 ? session->codecCtx->bit_rate / 1000 : session->fmtCtx->bit_rate / 1000);
    const char *codecName = session->codecCtx->codec && session->codecCtx->codec->name
        ? session->codecCtx->codec->name
        : "ffmpeg";
    jstring codecJStr = safeJString(env, codecName ? codecName : "ffmpeg");
    jstring emptyErr = safeJString(env, "");
    return env->NewObject(
        infoCls,
        ctor,
        reinterpret_cast<jlong>(session),
        session->outputSampleRate,
        session->outputChannels,
        session->bytesPerSample * 8,
        static_cast<jlong>(durationMs),
        bitrateKbps,
        codecJStr,
        session->outputSampleFmt == AV_SAMPLE_FMT_FLT ? JNI_TRUE : JNI_FALSE,
        emptyErr
    );
#else
    jclass infoCls = env->FindClass("com/sureshsoudararajan/yaazh/core/audio/ffmpeg/FfmpegOpenResult");
    jmethodID ctor = env->GetMethodID(infoCls, "<init>", "(JIIIJILjava/lang/String;ZLjava/lang/String;)V");
    jstring empty = env->NewStringUTF("");
    jstring err = env->NewStringUTF("FFmpeg native libraries not built");
    return env->NewObject(infoCls, ctor, 0L, 0, 0, 0, 0L, 0, empty, JNI_FALSE, err);
#endif
}

JNIEXPORT jint JNICALL
Java_com_sureshsoudararajan_yaazh_core_audio_ffmpeg_FfmpegNativeBridge_nativeReadPcm(
    JNIEnv *env, jobject, jlong handle, jobject directOutBuffer, jint maxBytes
) {
#if YAAZH_HAS_FFMPEG
    auto *session = reinterpret_cast<FfmpegSession *>(handle);
    if (!session || !directOutBuffer || maxBytes <= 0) return -2;

    auto *dst = static_cast<uint8_t *>(env->GetDirectBufferAddress(directOutBuffer));
    if (!dst) return -2;

    int written = 0;

    auto drainResidual = [&]() {
        if (session->pcmResidualOffset < session->pcmResidual.size()) {
            size_t avail = session->pcmResidual.size() - session->pcmResidualOffset;
            size_t toCopy = std::min(avail, static_cast<size_t>(maxBytes - written));
            if (toCopy > 0) {
                std::memcpy(dst + written, session->pcmResidual.data() + session->pcmResidualOffset, toCopy);
                session->pcmResidualOffset += toCopy;
                written += static_cast<int>(toCopy);
            }
            if (session->pcmResidualOffset >= session->pcmResidual.size()) {
                session->pcmResidual.clear();
                session->pcmResidualOffset = 0;
            }
        }
    };

    drainResidual();
    while (written < maxBytes) {
        int recvRet = avcodec_receive_frame(session->codecCtx, session->frame);
        if (recvRet == 0) {
            session->consecutiveErrors = 0;
            int outSamples = swr_get_out_samples(session->swrCtx, session->frame->nb_samples);
            if (outSamples > 0) {
                size_t neededBytes = static_cast<size_t>(outSamples) * session->outputChannels * session->bytesPerSample;
                std::vector<uint8_t> temp(neededBytes);
                uint8_t *outPlanes[1] = { temp.data() };
                int converted = swr_convert(
                    session->swrCtx,
                    outPlanes,
                    outSamples,
                    const_cast<const uint8_t **>(session->frame->extended_data),
                    session->frame->nb_samples
                );
                if (converted > 0) {
                    size_t actualBytes = static_cast<size_t>(converted) * session->outputChannels * session->bytesPerSample;
                    session->pcmResidual.assign(temp.begin(), temp.begin() + actualBytes);
                    session->pcmResidualOffset = 0;
                    drainResidual();
                }
            }
            av_frame_unref(session->frame);
            continue;
        } else if (recvRet == AVERROR_EOF) {
            session->eofReached = true;
            break;
        } else if (recvRet != AVERROR(EAGAIN)) {
            if (++session->consecutiveErrors > kMaxConsecutiveErrors) {
                return written > 0 ? written : -2;
            }
        }

        if (session->eofReached) break;

        int readRet = av_read_frame(session->fmtCtx, session->packet);
        if (readRet == AVERROR_EOF) {
            avcodec_send_packet(session->codecCtx, nullptr); // flush decoder
            session->eofReached = true;
            continue;
        } else if (readRet < 0) {
            if (++session->consecutiveErrors > kMaxConsecutiveErrors) {
                return written > 0 ? written : -2;
            }
            continue;
        }

        if (session->packet->stream_index == session->audioStreamIndex) {
            int sendRet = avcodec_send_packet(session->codecCtx, session->packet);
            if (sendRet < 0 && sendRet != AVERROR(EAGAIN)) {
                ++session->consecutiveErrors;
            }
        }
        av_packet_unref(session->packet);
        if (session->consecutiveErrors > kMaxConsecutiveErrors) {
            return written > 0 ? written : -2;
        }
    }

    return (written == 0 && session->eofReached) ? -1 : written;
#else
    return -2;
#endif
}

JNIEXPORT jboolean JNICALL
Java_com_sureshsoudararajan_yaazh_core_audio_ffmpeg_FfmpegNativeBridge_nativeSeek(
    JNIEnv *, jobject, jlong handle, jlong positionMs
) {
#if YAAZH_HAS_FFMPEG
    auto *session = reinterpret_cast<FfmpegSession *>(handle);
    if (!session || !session->fmtCtx || session->audioStreamIndex < 0) return JNI_FALSE;

    AVStream *stream = session->fmtCtx->streams[session->audioStreamIndex];
    int64_t targetTs = av_rescale_q(
        std::max<int64_t>(0, positionMs),
        AVRational{1, 1000},
        stream->time_base
    );
    int ret = av_seek_frame(session->fmtCtx, session->audioStreamIndex, targetTs, AVSEEK_FLAG_BACKWARD);
    if (ret < 0) {
        int64_t globalTs = std::max<int64_t>(0, positionMs) * (AV_TIME_BASE / 1000);
        ret = av_seek_frame(session->fmtCtx, -1, globalTs, AVSEEK_FLAG_BACKWARD);
    }
    if (ret >= 0) {
        avcodec_flush_buffers(session->codecCtx);
        swr_init(session->swrCtx);
        session->pcmResidual.clear();
        session->pcmResidualOffset = 0;
        session->eofReached = false;
        session->consecutiveErrors = 0;
        return JNI_TRUE;
    }
    return JNI_FALSE;
#else
    return JNI_FALSE;
#endif
}

JNIEXPORT jobject JNICALL
Java_com_sureshsoudararajan_yaazh_core_audio_ffmpeg_FfmpegNativeBridge_nativeProbeMetadata(
    JNIEnv *env, jobject, jobject bridge
) {
    jclass probeCls = env->FindClass("com/sureshsoudararajan/yaazh/core/audio/ffmpeg/FfmpegProbeInfo");
    if (!probeCls) return nullptr;
    jmethodID ctor = env->GetMethodID(
        probeCls,
        "<init>",
        "(Ljava/lang/String;IIIIJLjava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;[B)V"
    );
    if (!ctor) return nullptr;
#if YAAZH_HAS_FFMPEG
    std::string error;
    FfmpegSession *session = openInternal(env, bridge, JNI_FALSE, &error);
    if (!session) return nullptr;

    AVStream *stream = session->fmtCtx->streams[session->audioStreamIndex];
    AVDictionary *fmtMeta = session->fmtCtx->metadata;
    AVDictionary *stmMeta = stream->metadata;

    const char *codecName = session->codecCtx->codec && session->codecCtx->codec->name
        ? session->codecCtx->codec->name : "";
    int bitsPerSample = session->codecCtx->bits_per_raw_sample > 0
        ? session->codecCtx->bits_per_raw_sample
        : av_get_bytes_per_sample(session->codecCtx->sample_fmt) * 8;
    int64_t durationMs = (session->fmtCtx->duration != AV_NOPTS_VALUE && session->fmtCtx->duration > 0)
        ? (session->fmtCtx->duration * 1000LL) / AV_TIME_BASE : 0L;
    int bitrateKbps = static_cast<int>(session->codecCtx->bit_rate > 0 ? session->codecCtx->bit_rate / 1000 : session->fmtCtx->bit_rate / 1000);

    auto jstr = [&](const std::string &s) -> jstring { return safeJString(env, s); };

    jbyteArray artArray = nullptr;
    for (unsigned int i = 0; i < session->fmtCtx->nb_streams; ++i) {
        AVStream *s = session->fmtCtx->streams[i];
        if ((s->disposition & AV_DISPOSITION_ATTACHED_PIC) &&
            s->attached_pic.size > 0 &&
            s->attached_pic.size <= kMaxAttachedPicBytes &&
            s->attached_pic.data) {
            artArray = env->NewByteArray(static_cast<jsize>(s->attached_pic.size));
            if (env->ExceptionCheck() || !artArray) {
                if (env->ExceptionCheck()) env->ExceptionClear();
                artArray = nullptr;
                LOGW("Skipping attached artwork of %d bytes due to JNI OOM", s->attached_pic.size);
            } else {
                env->SetByteArrayRegion(artArray, 0, static_cast<jsize>(s->attached_pic.size), reinterpret_cast<const jbyte *>(s->attached_pic.data));
            }
            break;
        }
    }

    jobject result = env->NewObject(
        probeCls,
        ctor,
        safeJString(env, codecName ? codecName : ""),
        session->outputSampleRate,
        bitsPerSample,
        session->outputChannels,
        bitrateKbps,
        static_cast<jlong>(durationMs),
        jstr(lookupDict(fmtMeta, stmMeta, "title")),
        jstr(lookupDict(fmtMeta, stmMeta, "artist")),
        jstr(lookupDict(fmtMeta, stmMeta, "album")),
        jstr(lookupDict(fmtMeta, stmMeta, "album_artist")),
        jstr(lookupDict(fmtMeta, stmMeta, "genre")),
        jstr(lookupDict(fmtMeta, stmMeta, "date")),
        jstr(lookupDict(fmtMeta, stmMeta, "track")),
        jstr(lookupDict(fmtMeta, stmMeta, "disc")),
        jstr(lookupDict(fmtMeta, stmMeta, "composer")),
        jstr(lookupDict(fmtMeta, stmMeta, "lyrics")),
        jstr(lookupDict(fmtMeta, stmMeta, "REPLAYGAIN_TRACK_GAIN")),
        artArray
    );
    destroySession(env, session);
    return result;
#else
    return nullptr;
#endif
}

JNIEXPORT void JNICALL
Java_com_sureshsoudararajan_yaazh_core_audio_ffmpeg_FfmpegNativeBridge_nativeCloseSession(
    JNIEnv *env, jobject, jlong handle
) {
#if YAAZH_HAS_FFMPEG
    auto *session = reinterpret_cast<FfmpegSession *>(handle);
    destroySession(env, session);
#endif
}

} // extern "C"
