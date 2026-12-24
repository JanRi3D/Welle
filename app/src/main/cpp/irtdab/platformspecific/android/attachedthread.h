/*
 * This file is a part of IRT DAB library.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 *
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 */

#ifndef ATTACHEDTHREAD_H
#define ATTACHEDTHREAD_H

#include <jni.h>
#include <pthread.h>

/*
 * Welle patch: the JNIEnv of the calling thread, nullptr if there is none to get. A native thread is attached
 * by its first call and detached when it ends; doing both for every audio frame and every USB transfer
 * created thousands of java.lang.Thread objects per minute.
 */
inline JNIEnv* attachedThreadEnv(JavaVM* javaVm) {
    static const pthread_key_t detachAtThreadEnd = [] {
        pthread_key_t key;
        pthread_key_create(&key, [](void* vm) { static_cast<JavaVM*>(vm)->DetachCurrentThread(); });
        return key;
    }();

    JNIEnv* env{nullptr};
    if(javaVm->GetEnv((void**)&env, JNI_VERSION_1_6) == JNI_EDETACHED) {
        if(javaVm->AttachCurrentThread(&env, nullptr) != JNI_OK) {
            return nullptr;
        }
        pthread_setspecific(detachAtThreadEnd, javaVm);
    }
    return env;
}

#endif // ATTACHEDTHREAD_H
