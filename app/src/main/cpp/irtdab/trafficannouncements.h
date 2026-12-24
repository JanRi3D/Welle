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

#ifndef TRAFFICANNOUNCEMENTS_H
#define TRAFFICANNOUNCEMENTS_H

#include <chrono>
#include <cstdint>
#include <functional>
#include <map>
#include <mutex>
#include <vector>

#include "fig_00_ext_18.h"
#include "fig_00_ext_19.h"

/*
 * Welle patch: finds out when a service of the tuned ensemble starts and ends traffic news that are meant
 * for the listeners of the running service (EN 300 401 clause 8.1.6).
 *
 * FIG 0/18 names the clusters whose announcements a service takes over, FIG 0/19 the sub-channel that carries
 * the announcement of a cluster. The FIGs arrive on the thread of the parser, changes() belongs to the command thread.
 */
class TrafficAnnouncements {

public:
    using Clock = std::chrono::steady_clock;

    struct Change {
        uint16_t serviceId;
        bool isActive;
    };

    // Programme service whose primary audio component is in the sub-channel, 0 if there is none.
    using ServiceOnSubchannel = std::function<uint16_t(uint8_t subchannelId)>;

    void reset();

    void ensembleInformationReceived(Clock::time_point now);
    void supportReceived(const Fig_00_Ext_18& fig18);
    void switchingReceived(const Fig_00_Ext_19& fig19, Clock::time_point now);

    // Every start and every end is returned once.
    std::vector<Change> changes(uint16_t runningServiceId, uint8_t runningSubchannelId, const ServiceOnSubchannel& serviceOnSubchannel, Clock::time_point now);

private:
    struct Announcement {
        uint8_t subchannelId;
        Clock::duration receptionTime;
        Clock::time_point lastRepetition;
    };

    void dropSilentAnnouncements(Clock::time_point now);
    bool isAnnouncing(uint8_t subchannelId) const;

    std::mutex m_mutex;

    std::map<uint16_t, std::vector<uint8_t>> m_clusters;    // by service, only services that take over traffic news
    std::map<uint8_t, Announcement> m_announcements;        // traffic news on the air by cluster
    std::map<uint8_t, uint16_t> m_startedServices;          // by sub-channel, start returned but not the end

    // Time with reception, measured by the FIG 0/0 that is sent every 96 ms.
    Clock::duration m_receptionTime{0};
    Clock::time_point m_lastEnsembleInformation;
};

#endif // TRAFFICANNOUNCEMENTS_H
