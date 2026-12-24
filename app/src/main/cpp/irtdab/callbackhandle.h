/*
 * Copyright (C) 2018 IRT GmbH
 *
 * Author:
 *  Fabian Sattler
 *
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

#ifndef CALLBACKHANDLE
#define CALLBACKHANDLE

#include <memory>
#include <vector>
#include <algorithm>
#include <mutex>

#include <iostream>

/**
 * Dispatches function on a number of callbacks and cleans up callbacks when
 * they are dead.
 *
 * Welle patch: callbacks are added on one thread while another one dispatches, so the list has a lock.
 * The callbacks are called without it, they may add callbacks themselves.
 */
template <typename C> class CallbackDispatcher final {

public:
    ~CallbackDispatcher() { }

    std::shared_ptr<C> add(C&& callback) {
        auto shared = std::make_shared<C>(callback);
        std::lock_guard<std::mutex> lock(this->mutex);
        this->callbacks.push_back(shared);
        return shared;
    }

    std::shared_ptr<C> add(C& callback) {
        auto shared = std::make_shared<C>(callback);
        std::lock_guard<std::mutex> lock(this->mutex);
        this->callbacks.push_back(shared);
        return shared;
    }

    bool hasCallbacks() {
        std::lock_guard<std::mutex> lock(this->mutex);
        return !callbacks.empty();
    }

    template <typename ...A>
    void invoke(A && ... args) {
        std::vector<std::shared_ptr<C>> living;
        {
            std::lock_guard<std::mutex> lock(this->mutex);
            // Remove all callbacks that are gone
            this->callbacks.erase(std::remove_if(this->callbacks.begin(), this->callbacks.end(), [] (const std::weak_ptr<C>& callback) { return callback.expired(); }), this->callbacks.end());
            for (const auto& callback : this->callbacks) {
                if (auto shared = callback.lock()) {
                    living.push_back(std::move(shared));
                }
            }
        }

        for (const auto& callback : living) {
            (*callback)(std::forward<A>(args)...);
        }
    }

private:
    std::vector<std::weak_ptr<C>> callbacks;
    std::mutex mutex;
};

#endif // CALLBACKHANDLE

