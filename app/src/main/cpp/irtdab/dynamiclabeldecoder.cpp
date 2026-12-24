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

#include "dynamiclabeldecoder.h"

#include <iostream>
#include <iomanip>

#include "global_definitions.h"
#include "datatypes.h"

DynamiclabelDecoder::DynamiclabelDecoder() {

}

DynamiclabelDecoder::~DynamiclabelDecoder() {

}

registeredtables::USERAPPLICATIONTYPE DynamiclabelDecoder::getUserApplicationType() const {
    return registeredtables::USERAPPLICATIONTYPE::DYNAMIC_LABEL;
}

void DynamiclabelDecoder::reset() {
    std::cout << m_logTag << " Reseting..." << std::endl;
    m_dlsData.clear();
    m_dlsFullData.clear();
    m_dlsFullSegNum = 0;
    m_dlsIsComplete = false;
    m_dlsToggle = false;
    m_linksSeen = 0;
    m_labelsToHold = 0;
    m_currentDlsCharset = 0xFF;
}

void DynamiclabelDecoder::applicationDataInput(const std::vector<uint8_t>& appData, uint8_t dataType) {
    if(dataType == DLS_DATAGROUP_START) {
        m_dlsData = appData;
    }

    if(dataType == DLS_DATAGROUP_CONTINUATION) {
        //std::cout << m_logTag << " DLS_DATAGROUP_CONTINUATION Empty: " << std::boolalpha << m_dlsData.empty() << std::noboolalpha << " " << std::string(xpadDataSubfield.begin(), xpadDataSubfield.end()) << std::endl;
        if(!m_dlsData.empty()) {
            m_dlsData.insert(m_dlsData.end(), appData.begin(), appData.end());
        }
    }

    // Welle patch: a segment is evaluated as soon as it is complete. Upstream did that when the next one began, which can
    // take seconds, and lost some of them on the way.
    const size_t segmentLength = getSegmentLength();
    if(segmentLength != 0 && m_dlsData.size() >= segmentLength) {
        std::vector<uint8_t> dlsData(m_dlsData.begin(), m_dlsData.begin() + segmentLength);
        m_dlsData.clear();

        if(CRC_CCITT_CHECK(dlsData.data(), static_cast<uint16_t>(segmentLength))) {
            auto dlIter = dlsData.begin();

            bool toggleBit = (*dlIter & 0x80) >> 7 != 0;
            uint8_t firstLast = static_cast<uint8_t>((*dlIter & 0x60) >> 5);
            auto segType = static_cast<SEGMENT_TYPE>(firstLast);
            bool commandFlag = static_cast<uint8_t>((*dlIter & 0x10) >> 4);

            if(!commandFlag) {
                uint8_t length = static_cast<uint8_t>((*dlIter++ & 0x0F) + 1);

                // Welle patch: all segments of a label have the same toggle bit. When the first one got lost, the others must
                // not be added to the label before.
                if(segType == SEGMENT_TYPE::FIRST || segType == SEGMENT_TYPE::ONE_AND_ONLY) {
                    m_dlsToggle = toggleBit;
                } else if(toggleBit != m_dlsToggle) {
                    m_dlsFullData.clear();
                    return;
                }

                if(segType == SEGMENT_TYPE::FIRST) {
                    m_currentDlsCharset = static_cast<uint8_t>((*dlIter & 0xF0) >> 4);
                    uint8_t rfa = static_cast<uint8_t>((*dlIter++ & 0x0F));

                    m_dlsFullData.clear();
                    m_dlsFullSegNum = 0;
                    m_dlsIsComplete = false;

                    m_dlsFullData.insert(m_dlsFullData.end(), dlIter, dlIter+length);

                    //std::cout << m_logTag  << " SEGMENT_TYPE::FIRS: " << std::string(m_dlsFullData.begin(), m_dlsFullData.end()) << std::endl;
                }

                if(segType == SEGMENT_TYPE::INTERMEDIATE) {
                    bool rfa = static_cast<bool>((*dlIter & 0x80) >> 7);
                    uint8_t segNum = static_cast<uint8_t >((*dlIter++ & 0x70) >> 4);

                    if(!m_dlsFullData.empty() && !m_dlsIsComplete) {
                        if(segNum != m_dlsFullSegNum+1) {
                            std::cout << m_logTag << "DLS intermediate SegNum discontinuation: " << +segNum << " : " << +m_dlsFullSegNum << std::endl;
                            m_dlsFullData.clear();
                            m_dlsFullSegNum = 0;
                            return;
                        }

                        m_dlsFullSegNum = segNum;

                        m_dlsFullData.insert(m_dlsFullData.end(), dlIter, dlIter+length);

                        //std::cout << m_logTag  << " SEGMENT_TYPE::INTER: " << std::string(m_dlsFullData.begin(), m_dlsFullData.end()) << std::endl;
                    }
                }

                if(segType == SEGMENT_TYPE::LAST) {
                    bool rfa = static_cast<bool>((*dlIter & 0x80) >> 7);
                    uint8_t segNum = static_cast<uint8_t>((*dlIter++ & 0x70) >> 4);

                    // Welle patch: a repeated last segment was added to the finished label once more.
                    if(!m_dlsFullData.empty() && !m_dlsIsComplete) {
                        if(segNum != m_dlsFullSegNum+1) {
                            std::cout << m_logTag << "DLS last SegNum discontinuation: " << +segNum << " : " << +m_dlsFullSegNum << std::endl;
                            m_dlsFullData.clear();
                            m_dlsFullSegNum = 0;
                            return;
                        }

                        m_dlsFullData.insert(m_dlsFullData.end(), dlIter, dlIter+length);

                        //std::cout << m_logTag  << " SEGMENT_TYPE::LAST: " << std::string(m_dlsFullData.begin(), m_dlsFullData.end()) << std::endl;

                        m_dlsIsComplete = true;
                        if(!isDynamicPlusExpected()) {
                            DabDynamicLabel label;
                            label.dynamicLabel = std::string(m_dlsFullData.begin(), m_dlsFullData.end());
                            label.charset = m_currentDlsCharset;
                            m_userappDataDispatcher.invoke(std::make_shared<DabDynamicLabel>(label));
                        }
                    }
                }

                if(segType == SEGMENT_TYPE::ONE_AND_ONLY) {
                    //std::cout << m_logTag  << " SEGMENT_TYPE::ONE_AND_ONLY" << std::endl;

                    DabDynamicLabel label;
                    m_currentDlsCharset = label.charset = static_cast<uint8_t>((*dlIter & 0xF0) >> 4);
                    uint8_t rfa = static_cast<uint8_t>((*dlIter++ & 0x0F));

                    m_dlsFullData.clear();
                    m_dlsFullData.insert(m_dlsFullData.end(), dlIter, dlIter+length);

                    label.dynamicLabel = std::string(dlIter, dlIter+length);

                    m_dlsIsComplete = true;
                    if(!isDynamicPlusExpected()) {
                        m_userappDataDispatcher.invoke(std::make_shared<DabDynamicLabel>(label));
                    }

                    m_dlsFullSegNum = 0;
                }
            } else {
                //std::cout << m_logTag << " CommandFlag: " << +(*dlIter & 0x0F) << ", Size: " << +dlsData.size() << std::endl;

                DLS_COMMAND command = static_cast<DLS_COMMAND>(*dlIter++ & 0x0F);
                switch (command) {
                    case DLS_COMMAND::CLEAR_DISPLAY: {
                        //std::cout << m_logTag << " DLS_DATAGROUP COMMAND Clear Display " << std::endl;
                        break;
                    }
                    case DLS_COMMAND::DL_PLUS_COMMAND: {
                        //Field 2
                        //First flag = 1
                        bool linkBit{false};
                        if(segType == SEGMENT_TYPE::FIRST || segType == SEGMENT_TYPE::ONE_AND_ONLY) {
                            linkBit = (*dlIter & 0x80) >> 7 != 0;
                        }
                        //First flag = 0
                        if(segType == SEGMENT_TYPE::INTERMEDIATE || segType == SEGMENT_TYPE::LAST) {
                            linkBit = (*dlIter & 0x80) >> 7 != 0;
                            uint8_t segNum = static_cast<uint8_t>((*dlIter & 0x70) >> 4);
                            //std::cout << m_logTag << " DLPLUS SegNum: " << + segNum << std::endl;
                        }

                        //Field 3
                        uint8_t dlCommandLength = static_cast<uint8_t>((*dlIter++ & 0x0F));

                        uint8_t cId = static_cast<uint8_t>((*dlIter & 0xF0) >> 4);
                        //uint8_t cb = (*dlIter++ & 0x0F);

                        if(cId == 0x00) {
                            if(!m_dlsFullData.empty() && m_dlsIsComplete && !isForAnotherLabel(linkBit)) {
                                m_labelsToHold = MAX_LABELS_TO_HOLD;

                                DabDynamicLabel label;
                                label.dynamicLabel = std::string(m_dlsFullData.begin(), m_dlsFullData.end());
                                label.charset = m_currentDlsCharset;

                                label.itemToggle = (*dlIter & 0x08) >> 3 != 0;
                                label.itemRunning = (*dlIter & 0x04) >> 2 != 0;

                                //Field 3: this 4-bit field, expressed as an unsigned binary number, shall specify the number of bytes in the DL Command field minus 1.
                                uint8_t numTags = static_cast<uint8_t>((*dlIter++ & 0x03) + 1);
                                //std::cout << m_logTag << " DLPLUS NumTags: " << +numTags << std::endl;
                                auto tagsEnd = dlsData.end() - 2;
                                for(uint8_t i = 0; i < numTags && tagsEnd - dlIter >= 3; i++) {
                                    DabDynamicLabelPlusTag dlItem;

                                    //bool rfa = (*dlIter & 0x80) >> 7;
                                    dlItem.contentType = static_cast<DynamiclabelDecoder::DL_PLUS_CONTENT_TYPE>(*dlIter++ & 0x7F);
                                    //bool rfa = (*dlIter & 0x80) >> 7;
                                    uint8_t startMarker = static_cast<uint8_t>(*dlIter++ & 0x7F);
                                    //bool rfa = (*dlIter & 0x80) >> 7;
                                    uint8_t lengthMarker = static_cast<uint8_t>(*dlIter++ & 0x7F);

                                    if(dlItem.contentType != DynamiclabelDecoder::DL_PLUS_CONTENT_TYPE::DUMMY) {
                                        dlItem.dlPlusTagText = getCharacters(startMarker, lengthMarker+1);

                                        //std::cout << m_logTag << " DLPLUS ContentType: " << +dlItem.contentType << " Start: " << +startMarker << " Length: " << +lengthMarker << std::endl;
                                        //std::cout << m_logTag << " DLPLUS: " << DynamiclabelDecoder::DL_PLUS_CONTENT_TYPE_STRING[dlItem.contentType] << " : " << dlItem.dlPlusTagText << std::endl;
                                    }

                                    label.dlPlusTags.push_back(dlItem);
                                    //std::cout << m_logTag << " DLPLUS Items: " << +label.dlPlusTags.size() << std::endl;
                                }

                                m_userappDataDispatcher.invoke(std::make_shared<DabDynamicLabel>(label));
                            }
                        }

                        break;
                    }
                    default:
                        break;
                }
            }
        }

    }
}

// Welle patch: the length of the segment with its CRC, as its first two bytes tell it. 0 if they are not there yet.
size_t DynamiclabelDecoder::getSegmentLength() const {
    if(m_dlsData.size() < 2) {
        return 0;
    }

    const bool isCommand = (m_dlsData[0] & 0x10) != 0;
    if(isCommand && (m_dlsData[0] & 0x0F) != DLS_COMMAND::DL_PLUS_COMMAND) {
        return 4;
    }
    return ((isCommand ? m_dlsData[1] : m_dlsData[0]) & 0x0F) + 5;
}

// Welle patch: a label waits for its DL Plus command, but not for ever, because a station may stop sending them.
bool DynamiclabelDecoder::isDynamicPlusExpected() {
    if(m_labelsToHold == 0) {
        return false;
    }
    --m_labelsToHold;
    return true;
}

// Welle patch: a DL Plus command has the toggle bit of its label (TS 102 980). When that label got lost, the command must not
// cut its title out of the one before. That only counts once the station has linked labels of both kinds, not all do.
bool DynamiclabelDecoder::isForAnotherLabel(bool linkBit) {
    if(linkBit == m_dlsToggle) {
        m_linksSeen |= linkBit ? 2 : 1;
        return false;
    }
    return m_linksSeen == 3;
}

// Welle patch: the markers of DL Plus count characters, which can have more than one byte, and may point past the end.
std::string DynamiclabelDecoder::getCharacters(int start, int count) const {
    std::string text;
    int character = -1;
    for(size_t i = 0; i < m_dlsFullData.size(); i++) {
        bool isFirstByte = m_currentDlsCharset == 6 ? i % 2 == 0 : m_currentDlsCharset == 15 ? (m_dlsFullData[i] & 0xC0) != 0x80 : true;
        if(isFirstByte) {
            ++character;
        }
        if(character >= start && character < start + count) {
            text.push_back(static_cast<char>(m_dlsFullData[i]));
        }
    }
    return text;
}

std::shared_ptr<DabUserapplicationDecoder::UserapplicationDataCallback> DynamiclabelDecoder::registerUserapplicationDataCallback(DabUserapplicationDecoder::UserapplicationDataCallback appSpecificDataCallback) {
    return m_userappDataDispatcher.add(appSpecificDataCallback);
}

const std::string DynamiclabelDecoder::DL_PLUS_CONTENT_TYPE_STRING[] {
    "DUMMY",
    "ITEM_TITLE",
    "ITEM_ALBUM",
    "ITEM_TRACKNUMBER",
    "ITEM_ARTIST",
    "ITEM_COMPOSITION",
    "ITEM_MOVEMENT",
    "ITEM_CONDUCTOR",
    "ITEM_COMPOSER",
    "ITEM_BAND",
    "ITEM_COMMENT",
    "ITEM_GENRE",
    "INFO_NEWS",
    "INFO_NEWS_LOCAL",
    "INFO_STOCKMARKET",
    "INFO_SPORT",
    "INFO_LOTTERY",
    "INFO_HOROSCOPE",
    "INFO_DAILY_DIVERSION",
    "INFO_HEALTH",
    "INFO_EVENT",
    "INFO_SCENE",
    "INFO_CINEMA",
    "INFO_TV",
    "INFO_DATE_TIME",
    "INFO_WEATHER",
    "INFO_TRAFFIC",
    "INFO_ALARM",
    "INFO_ADVERTISEMENT",
    "INFO_URL",
    "INFO_OTHER",
    "STATIONNAME_SHORT",
    "STATIONNAME_LONG",
    "PROGRAMME_NOW",
    "PROGRAMME_NEXT",
    "PROGRAMME_PART",
    "PROGRAMME_HOST",
    "PROGRAMME_EDITORIAL_STAFF",
    "PROGRAMME_FREQUENCY",
    "PROGRAMME_HOMEPAGE",
    "PROGRAMME_SUBCHANNEL",
    "PHONE_HOTLINE",
    "PHONE_STUDIO",
    "PHONE_OTHER",
    "SMS_STUDIO",
    "SMS_OTHER",
    "EMAIL_HOTLINE",
    "EMAIL_STUDIO",
    "EMAIL_OTHER",
    "MMS_OTHER",
    "CHAT",
    "CHAT_CENTER",
    "VOTE_QUESTION",
    "VOTE_CENTRE",

    "RFU_1",
    "RFU_2",

    "PRIVATE_CLASS_1",
    "PRIVATE_CLASS_2",
    "PRIVATE_CLASS_3",

    "DESCRIPTOR_PLACE",
    "DESCRIPTOR_APPOINTMENT",
    "DESCRIPTOR_IDENTIFIER",
    "DESCRIPTOR_PURCHASE",
    "DESCRIPTOR_GET_DATA"
};
