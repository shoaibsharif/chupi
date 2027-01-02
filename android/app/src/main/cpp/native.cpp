#include <jni.h>
#include <string>
#include <vector>
#include <fstream>
#include <mutex>
#include "tinyasr.h"
#include "tinylid.h"

namespace {
std::mutex guard;
TinylidModel* lid = nullptr;
tinyasr_models* model = nullptr;
std::string loaded;

std::string str(JNIEnv* env, jstring value) {
    auto chars = env->GetStringUTFChars(value, nullptr);
    std::string out(chars);
    env->ReleaseStringUTFChars(value, chars);
    return out;
}

std::vector<uint8_t> readFile(const std::string& path) {
    std::ifstream stream(path, std::ios::binary | std::ios::ate);
    if (!stream || stream.tellg() <= 0) return {};
    std::vector<uint8_t> data(stream.tellg());
    stream.seekg(0);
    stream.read(reinterpret_cast<char*>(data.data()), data.size());
    return data;
}

jbyteArray result(JNIEnv* env, const std::string& bytes) {
    auto out = env->NewByteArray(bytes.size());
    env->SetByteArrayRegion(out, 0, bytes.size(), reinterpret_cast<const jbyte*>(bytes.data()));
    return out;
}
}

// One decoder per process. The capture thread never touches the model.
extern "C" JNIEXPORT jbyteArray JNICALL Java_sh_shoaib_chupi_NativeSpeech_decode(
    JNIEnv* env, jobject, jstring directory, jstring custom, jstring requested,
    jstring previous, jbyteArray dictionary, jshortArray input) {
    std::lock_guard<std::mutex> lock(guard);
    auto root = str(env, directory) + "/";
    auto vad = root + "silero_vad.onnx";
    auto file = str(env, custom);
    auto lang = str(env, requested);
    std::string context(env->GetArrayLength(dictionary), '\0');
    env->GetByteArrayRegion(dictionary, 0, context.size(), reinterpret_cast<jbyte*>(context.data()));
    auto n = env->GetArrayLength(input);
    std::vector<float> pcm(n);
    auto samples = env->GetShortArrayElements(input, nullptr);
    for (int i = 0; i < n; i++) pcm[i] = samples[i] / 32768.f;
    env->ReleaseShortArrayElements(input, samples, JNI_ABORT);
    if (lang == "auto" && file.empty()) {
        if (!lid) {
            auto data = readFile(root + "tinylid.bin");
            auto v = readFile(vad);
            lid = tinylid_load(data.data(), data.size());
            if (!lid || tinylid_set_vad(lid, v.data(), v.size()) != 0) {
                tinylid_free(lid);
                lid = nullptr;
                return nullptr;
            }
            tinylid_set_threads(lid, 3);
        }
        char code[32]{};
        float score = 0;
        auto status = tinylid_detect(lid, pcm.data(), n, "bn,en", code, sizeof(code), &score);
        lang = status == 1 && score >= .58f ? code : str(env, previous);
    }
    if (file.empty()) file = root + (lang == "bn" ? "bn.tzf" : "en-ru-uk.tzf");
    char error[512]{};
    if (!model || file != loaded) {
        tinyasr_free(model);
        model = tinyasr_load_file(file.c_str(), vad.c_str(), error, sizeof(error));
        if (!model) return nullptr;
        loaded = file;
        tinyasr_set_threads(model, 3);
    }
    if (lang == "auto") {
        const auto* first = tinyasr_lang(model, 0);
        if (!first) return nullptr;
        lang = first;
    }
    auto* stream = tinyasr_file_new(model, lang.c_str(), 4, error, sizeof(error));
    if (!stream) return nullptr;
    if (!context.empty()) {
        // The short Bangla name fixtures need a stronger hint than the default.
        // Larger bonuses can insert names in unrelated speech.
        tinyasr_file_set_context(stream, context.c_str(), nullptr, nullptr, lang == "bn" ? 2.5f : 0.f);
    }
    tinyasr_file_push(stream, pcm.data(), pcm.size());
    tinyasr_file_finish(stream);
    std::string out = lang + "\n";
    while (const auto* piece = tinyasr_file_next(stream)) {
        out += piece;
        out += "\n";
    }
    tinyasr_file_free(stream);
    return result(env, out);
}
