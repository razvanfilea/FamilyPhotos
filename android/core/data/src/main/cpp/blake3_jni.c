#include <errno.h>
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#include "blake3/blake3.h"

#define BUFFER_SIZE (256 * 1024)

static void throw_io_exception(JNIEnv *env, int error) {
    jclass exception = (*env)->FindClass(env, "java/io/IOException");
    if (exception != NULL) (*env)->ThrowNew(env, exception, strerror(error));
}

JNIEXPORT jstring JNICALL
Java_net_theluckycoder_familyphotos_core_data_repository_Blake3_hashFd(JNIEnv *env, jobject thiz, jint fd) {
    uint8_t *buffer = malloc(BUFFER_SIZE);
    if (buffer == NULL) {
        throw_io_exception(env, ENOMEM);
        return NULL;
    }

    blake3_hasher hasher;
    blake3_hasher_init(&hasher);
    ssize_t bytes_read;
    while ((bytes_read = read(fd, buffer, BUFFER_SIZE)) != 0) {
        if (bytes_read < 0) {
            if (errno == EINTR) continue;
            int error = errno;
            free(buffer);
            throw_io_exception(env, error);
            return NULL;
        }
        blake3_hasher_update(&hasher, buffer, (size_t) bytes_read);
    }
    free(buffer);

    uint8_t hash[BLAKE3_OUT_LEN];
    blake3_hasher_finalize(&hasher, hash, BLAKE3_OUT_LEN);

    static const char digits[] = "0123456789abcdef";
    char hex[BLAKE3_OUT_LEN * 2 + 1];
    for (size_t i = 0; i < BLAKE3_OUT_LEN; i++) {
        hex[i * 2] = digits[hash[i] >> 4];
        hex[i * 2 + 1] = digits[hash[i] & 0xf];
    }
    hex[BLAKE3_OUT_LEN * 2] = '\0';
    return (*env)->NewStringUTF(env, hex);
}
