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

#include "fig_00_ext_18.h"

#include <iostream>

Fig_00_Ext_18::Fig_00_Ext_18(const std::vector<uint8_t>& figData) : Fig_00(figData) {
    parseFigData(figData);
}

Fig_00_Ext_18::~Fig_00_Ext_18() {

}

void Fig_00_Ext_18::parseFigData(const std::vector<uint8_t>& figData) {
    auto figIter = figData.cbegin() +1;
    // Welle patch: an entry that is cut short ends the FIG, instead of being read past its end.
    while(figData.cend() - figIter >= 5) {
        AnnouncementSupport aSup;

        aSup.serviceId = static_cast<uint16_t>(figIter[0] << 8 | figIter[1]);
        uint16_t asuFlags = static_cast<uint16_t>(figIter[2] << 8 | figIter[3]);
        figIter += 4;

        for(int i = 0; i <= 15; i++) {
            bool supported = ((((asuFlags << i) >> 15) & 0x01)) != 0;
            if(supported) {
                aSup.supportedAnnouncements.push_back(static_cast<registeredtables::ANNOUNCEMENT_TYPE>(15-i));
            }
        }

        // Welle patch: the number of clusters has 5 bits (EN 300 401 clause 8.1.6.1), upstream took 3 of them.
        uint8_t numClusters = static_cast<uint8_t >((*figIter++ & 0x1F) & 0xFF);
        if(figData.cend() - figIter < numClusters) {
            break;
        }
        for(uint8_t i = 0; i < numClusters; i++) {
            uint8_t clusterId = static_cast<uint8_t >((*figIter++ & 0xFF));
            aSup.clusterIds.push_back(clusterId);
        }

        m_announcementSupports.push_back(aSup);
    }
}
