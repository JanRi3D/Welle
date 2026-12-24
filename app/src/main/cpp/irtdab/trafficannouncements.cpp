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

#include "trafficannouncements.h"

#include <algorithm>

// The FIG 0/19 of an announcement is repeated at least once per second (clause 8.1.6.2).
static constexpr std::chrono::seconds MAX_SILENCE_WITH_RECEPTION{5};
static constexpr std::chrono::seconds MAX_SILENCE{20};
static constexpr std::chrono::milliseconds MAX_ENSEMBLE_INFORMATION_GAP{500};

void TrafficAnnouncements::reset() {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_clusters.clear();
    m_announcements.clear();
    m_startedServices.clear();
}

void TrafficAnnouncements::ensembleInformationReceived(Clock::time_point now) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_receptionTime += std::min<Clock::duration>(now - m_lastEnsembleInformation, MAX_ENSEMBLE_INFORMATION_GAP);
    m_lastEnsembleInformation = now;
}

void TrafficAnnouncements::supportReceived(const Fig_00_Ext_18& fig18) {
    if(fig18.isOtherEnsemble()) {
        return;
    }

    std::lock_guard<std::mutex> lock(m_mutex);
    for(const auto& support : fig18.getAnnouncementSupports()) {
        const auto& types = support.supportedAnnouncements;
        if(std::find(types.cbegin(), types.cend(), registeredtables::ROAD_TRAFFIC_FLASH) != types.cend()) {
            m_clusters[support.serviceId] = support.clusterIds;
        } else {
            m_clusters.erase(support.serviceId);
        }
    }
}

void TrafficAnnouncements::switchingReceived(const Fig_00_Ext_19& fig19, Clock::time_point now) {
    if(fig19.isOtherEnsemble()) {
        return;
    }

    std::lock_guard<std::mutex> lock(m_mutex);
    for(const auto& switched : fig19.getSwitchedAnnouncements()) {
        const auto& types = switched.announcementsSwitched;
        if(std::find(types.cbegin(), types.cend(), registeredtables::ROAD_TRAFFIC_FLASH) != types.cend()) {
            m_announcements[switched.clusterId] = Announcement{switched.subchannelId, m_receptionTime, now};
        } else {
            auto announcement = m_announcements.find(switched.clusterId);
            if(announcement != m_announcements.end() && (types.empty() || announcement->second.subchannelId == switched.subchannelId)) {
                m_announcements.erase(announcement);
            }
        }
    }
}

std::vector<TrafficAnnouncements::Change> TrafficAnnouncements::changes(uint16_t runningServiceId, uint8_t runningSubchannelId, const ServiceOnSubchannel& serviceOnSubchannel, Clock::time_point now) {
    std::vector<Change> changes;

    std::lock_guard<std::mutex> lock(m_mutex);
    dropSilentAnnouncements(now);

    for(auto started = m_startedServices.begin(); started != m_startedServices.end();) {
        if(isAnnouncing(started->first)) {
            ++started;
        } else {
            changes.push_back(Change{started->second, false});
            started = m_startedServices.erase(started);
        }
    }

    auto clusters = m_clusters.find(runningServiceId);
    if(clusters != m_clusters.end()) {
        for(uint8_t clusterId : clusters->second) {
            auto announcement = m_announcements.find(clusterId);
            if(announcement == m_announcements.end()) {
                continue;
            }

            uint8_t subchannelId = announcement->second.subchannelId;
            if(m_startedServices.count(subchannelId) != 0) {
                continue;
            }

            // Services can share a sub-channel. If one of them is running, it is the one that is meant.
            uint16_t serviceId = subchannelId == runningSubchannelId ? runningServiceId : serviceOnSubchannel(subchannelId);
            if(serviceId != 0) {
                m_startedServices[subchannelId] = serviceId;
                changes.push_back(Change{serviceId, true});
            }
        }
    }

    return changes;
}

// The end of an announcement is only signalled for two seconds, so it can be missed.
void TrafficAnnouncements::dropSilentAnnouncements(Clock::time_point now) {
    for(auto announcement = m_announcements.begin(); announcement != m_announcements.end();) {
        if(m_receptionTime - announcement->second.receptionTime > MAX_SILENCE_WITH_RECEPTION || now - announcement->second.lastRepetition > MAX_SILENCE) {
            announcement = m_announcements.erase(announcement);
        } else {
            ++announcement;
        }
    }
}

bool TrafficAnnouncements::isAnnouncing(uint8_t subchannelId) const {
    return std::any_of(m_announcements.cbegin(), m_announcements.cend(), [subchannelId](const std::pair<const uint8_t, Announcement>& announcement) {
        return announcement.second.subchannelId == subchannelId;
    });
}
