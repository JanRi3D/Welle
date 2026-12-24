# Local changes to IRT's DAB library

Upstream: https://github.com/hradio/omri-usb, commit `12f4b8ede51509226da102952646b97cb3c5752f`
("Initial release", 2020-02-07), directory `omriusb/src/main/cpp`. Licence: LGPL-2.1
(`LICENSE`, and `thirdparty/fec/LICENSE` for KA9Q's Reed-Solomon code).

The library is built as its own shared object (`libirtdab.so`) and only talked to through
JNI, so it can be rebuilt or replaced independently of the app.

Every change is marked `Welle patch` in the source.

## What the app needs

| File | Change | Why |
|---|---|---|
| `platformspecific/android/ediinput.*` | removed, and its JNI entry points in `native-lib.cpp` | EDI-over-IP input is not used |
| `native-lib.cpp` | `startServiceScan` takes a start index | resume a stopped scan |
| `native-lib.cpp` | `tuneFreq` tunes, or reads the ensemble again when the frequency is tuned already | upstream did nothing; the app uses it when a station stays silent |
| `native-lib.cpp` | `std::cout` set to a failed state unless `DEBUGOUTPUT` | upstream formats log lines even when nobody reads them |
| `dabusbtunerinput.h`, `raontunerinput.*` | scan starts at the given table index; `scanProgress` reports the table index (41 = finished) instead of a percentage | the UI shows the channel being scanned |
| `raontunerinput.cpp` | `initializeSync` reports `TUNER_CALLBACK_FAILED` when the power-up handshake fails | upstream stayed silent, so an incompatible device looked like a hang |
| `raontunerinput.*` | `tunerPowerUp` uses 300 ms transfers and gives up after 5 I/O errors (`readRegisterChecked`); `switchPage` and `setRegister` take a timeout for it | VID 16c0 / PID 05dc is a shared id; reject foreign devices in seconds |
| `raontunerinput.cpp` | `setFrequency` ignores frequencies outside Band III | upstream detunes with `0xFFFFFFFF` and then read far past its lookup tables |
| `jusbdevice.*` | bulk transfers use `bulkTransfer(UsbEndpoint, byte[], int, int)` (API 12); the lookup of the API 18 overload with an offset is gone | on Android 4.2.2 the failed lookup left an exception pending and Dalvik aborted the process |
| `dabplusservicecomponentdecoder.cpp` | audio callback fires once per AAC access unit instead of once per superframe | MediaCodec expects one access unit per input buffer |
| `trafficannouncements.*` (added), `dabensemble.*` | which service of the ensemble, the running one included, starts and ends traffic news for the listeners of the running one: clusters from FIG 0/18, sub-channels from FIG 0/19. An announcement also ends when it was not repeated for 5 s of reception or for 20 s at all | upstream parsed both FIGs and told nobody; the end is only sent for a short time and can be missed |
| `raontunerinput.*`, `jtunerusbdevice.*` | `pollEnsembleChanges` passes these changes to `TunerUsb.trafficAnnouncement(int serviceId, boolean isActive)`; they are forgotten with another frequency, not with another service | the app switches to the news and back |
| `dabensemble.*`, `raontunerinput.*` | after the collection, FIG 0/0, 0/1 and 0/2 are still watched for the running service; when its sub-channel changes, the ensemble is read again (every 30 s at most) and the service goes on | a station fell silent for ever when its ensemble was reconfigured |
| `dabensemble.cpp` | FIG 0/1 and 0/2 of the next configuration are ignored | they are on the air some seconds before they are valid, and were mixed with the current ones |
| `dabensemble.cpp` | a sub-channel is added to every service that uses it | regional programmes share one most of the day; only the first of them could be found and played |
| `dabensemble.*` | the collection ends after about 10 s of reception, even if a service is still incomplete | one service without a label hid all others of the ensemble |
| `fig_01.h` | index of the characters of the short label (8 flags per byte, not 7) | short labels with letters from the second half of the label were wrong |
| `global_definitions.h`, `jtunerusbdevice.cpp` | `convertToUtf` converts labels of every charset and leaves out malformed characters | labels in UCS-2 were garbled, and `NewStringUTF` must never get malformed text: CheckJNI aborts the process |
| `jdabservice.*` | the dynamic label goes to Java as bytes with its charset (`setTextBytes`), as the DL Plus texts do | the same |

## Sound, text and slides

| File | Change | Why |
|---|---|---|
| `dabplusservicecomponentdecoder.*` | `synchronizeData` finds the next superframe where the last one ended, and lets the Reed-Solomon code repair its header before it is judged; only if that fails it looks for an earlier start, because a part of the data got lost | upstream judged the header as it was received: a single wrong bit in 11 bytes cost 120 ms of sound. With 1 % of wrong bytes 9 % of the sound was lost, now it is 0.6 % |
| `dabplusservicecomponentdecoder.*` | an access unit that is lost is replaced by the one from 120 ms before, once | each loss took its time from the reserve of the player, until the sound broke off |
| `dynamiclabeldecoder.*` | a segment is evaluated as soon as it is complete, with the length that it tells | upstream waited for the start of the next one, which can take seconds, lost segments after some errors, and cut off zeros that belonged to the CRC of a command |
| `dynamiclabeldecoder.*` | a label waits for its DL Plus command twice in a row at most | the text stood still for ever when a station stopped sending these commands |
| `dynamiclabeldecoder.*` | DL Plus markers count characters, and are checked against the label | upstream counted bytes, so title and artist were shifted behind the first umlaut in UTF-8, and read past the end of the label |
| `dynamiclabeldecoder.*` | a repeated last segment is not added to a finished label | the end of the text came twice |
| `dynamiclabeldecoder.*` | the segments of a label must have the same toggle bit | when the first segment got lost, the others were added to the label before |
| `dynamiclabeldecoder.*` | a DL Plus command whose link bit differs from the toggle bit of the label is ignored, once the station has linked labels of both kinds | when a label got lost, its command cut title and artist out of the one before |
| `paddecoder.cpp` | the start of a data group begins a new one, trimmed to the announced length | padding behind a short group failed its CRC, so the slide never came |
| `raontunerinput.cpp`, `dabplusservicecomponentdecoder.cpp`, `dabmpegservicecomponentdecoder.cpp`, `dabservicecomponentmscstreamaudio.cpp`, `paddecoder.cpp` | `setService` calls `flushBufferedComponentData`, which also drops unfinished frames and labels, on the thread of the decoder | a station that was opened again began with up to 100 ms of its old sound, and could show its old label with a wrong title |

## Threads

| File | Change | Why |
|---|---|---|
| `raontunerinput.*` | registers, tuning and `setService` belong to the command thread, or to the scan thread while there is a scan; other threads only queue commands | the parser and two command threads wrote registers at the same time |
| `raontunerinput.*` | `startService`, `stopService` and `stopServiceScan` are always queued and look at the state when it is their turn; `closeSubchannel` leaves the registers alone when none is open | a start after a stop, during the collection, or behind an aborted scan was dropped; a stop could close the wrong sub-channel |
| `raontunerinput.*` | `scanNext` is told which frequency it leaves; the end of a scan is reported last | two threads could ask for the next frequency, and one was skipped; commands after the end were lost |
| `raontunerinput.*`, `jusbdevice.*` | the destructor cancels all transfers and ends the threads in the order in which they use each other | detaching took up to 5 s per transfer, and the parser called into an object that was gone |
| `callbackhandle.h` | the list of callbacks has a lock, the callbacks are called without it | it was changed on one thread while another one walked through it |
| `jdabservice.*` | a gate between the decoder threads and the destructor; only the primary component gets callbacks | sound arrived in a service that was being destroyed; a secondary component took the text of the primary one |
| `ficparser.*` | the running flag is set by the constructor | a parser that was destroyed at once never ended |
| `dabensemble.*`, `raontunerinput.h` | `m_ensembleCollectFinished`, `m_isScanning` and `m_currentFrequency` are atomic; the first is cleared after the old parser has ended | they are shared by several threads |
| `dabservicecomponentmscstreamaudio.cpp` | the destructor ends the decoder first | its thread used members that were gone |
| `ficparser.cpp`, `dabplusservicecomponentdecoder.cpp`, `dabmpegservicecomponentdecoder.cpp` | destructors wake their thread, which otherwise looks once a second | an ensemble has a decoder thread per service; each woke 20 times a second, or took a whole core until its bitrate was known, and tuning waited for each to end |
| `concurrent_queue.h`, `raontunerinput.cpp` | no thread relies on the timeout of `tryPop` to go on or to end | built for Android versions before 11 it waits by the wall clock, which a car sets back when it gets the time from the satellites |

## Memory

| File | Change | Why |
|---|---|---|
| `platformspecific/android/attachedthread.h` (added), `jusbdevice.cpp`, `jdabservice.cpp` | a native thread is attached to the VM once and detached at its end | done for every frame and every transfer, it created thousands of `java.lang.Thread` objects per minute |
| `jusbdevice.cpp` | the global references to the connection and its endpoints are released | they were lost each time the adapter was plugged in |
| `jusbdevice.cpp`, `jdabservice.cpp` | exceptions of a full heap or of the USB service are cleared, and local references released on these ways, too | the next JNI call aborted the process; the table of local references of a thread that stays attached is full after 512 |
| `motdecoder.cpp` | at most 4 unfinished objects, of 1 MiB each | objects whose end was missed were kept for ever |
| `ficparser.*` | FIGs are copied to one buffer that is used again; `contains` takes its list by reference | two allocations and a copy of the whole list for each FIG, hundreds of times a second |

## Damaged data

Reception in a car is bad every day, and only a CRC of 16 bits protects the data.

| File | Change | Why |
|---|---|---|
| `ficparser.cpp` | a FIG that is longer than the rest of its FIB is ignored; its buffer has room for the FIG classes to read past the end | upstream read foreign memory |
| `ficparser.cpp` | FIG 0/4, 0/5, 0/6, 0/7, 0/10, 0/20, 0/21, 0/24, 0/25 and 0/26 are skipped | nobody uses them, and a frequency list of a reserved kind kept FIG 0/21 in an endless loop that filled the memory |
| `fig_00_ext_18.cpp`, `fig_00_ext_19.cpp` | lengths are checked; the number of clusters has 5 bits; the region byte is skipped | both read past the end, and took the region of one entry for the cluster of the next |
| `fig_00_ext_01.h` | the protection level has an initial value | it is used as an index |
| `dabmpegservicecomponentdecoder.*` | a frame header must have the right layer and bitrate; PAD must fit into its frame | sound that looked like a header shifted or doubled all later frames |
| `dabplusservicecomponentdecoder.cpp`, `paddecoder.cpp`, `motdecoder.cpp`, `slideshowdecoder.cpp`, `jdabservice.cpp` | every length and index is checked before it is used | upstream read outside of its buffers |

## Diagnostics

Nothing defines `DEBUGOUTPUT`. A build that needs the library's diagnostics defines it
(`target_compile_definitions(irtdab PRIVATE DEBUGOUTPUT)`); they appear in logcat under the
tag `std`.
