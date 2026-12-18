/**
 *  JBL MA710 AV Receiver (IP Control)
 *  Protocol: JBL MA Series IP Control v1.7 (TCP Port 50000)
 *  12-7-2026  - Code written with Gemini
 *  12-8 2026  - Cleanup, added volume adjustment value option and info logging : Gasssgs
 *  12-12 2026 - Added capability "Actuator" : Gassgs
 *  12-17 2026 - Changed "connection status" to "network status" [online/offline] : Gassgs
 *  12-18 2026 - Added capability "NetworkDevice" : Gassgs
 */

import groovy.transform.Field

metadata {
    definition (name: "JBL MA710 AV Receiver", namespace: "Gassgs", author: "Gemini") {
        capability "Actuator"
        capability "Initialize"
        capability "Refresh"
        capability "Switch"
        capability "AudioVolume"
        capability "MediaInputSource"
        capability "NetworkDevice"

        attribute "surroundMode", "string"
        attribute "partyMode", "string"
        attribute "networkStatus", "string"

        command "setInputSourceByName", [[
            name: "Input Source*",
            type: "ENUM",
            constraints: [
                "TV (ARC)", "HDMI 1", "HDMI 2", "HDMI 3", "HDMI 4", "HDMI 5", "HDMI 6",
                "Coax", "Optical", "Analog 1", "Analog 2", "Phono", "Bluetooth", "Network"
            ]
        ]]

        command "setSurroundMode", [[
            name: "Surround Mode*",
            type: "ENUM",
            constraints: [
                "Dolby Surround", "DTS Neural:X", "Stereo 2.0", "Stereo 2.1", "All Stereo", "Native"
            ]
        ]]

        command "setPartyMode", [[
            name: "State*",
            type: "ENUM",
            constraints: ["on", "off"]
        ]]

        command "sendHeartbeat"
    }

    preferences {
        input name: "ipAddress", type: "text", title: "Receiver IP Address", required: true
        input name: "port", type: "number", title: "TCP Port", defaultValue: 50000, required: true
        input name: "volumeInterval", type: "enum", title: "Volume change amount", defaultValue: "1", options: [
            "1": "1",
            "2": "2",
            "3": "3",
            "4": "4",
            "5": "5"
        ]
        input name: "pollInterval", type: "enum", title: "Keep-Alive / Poll Interval", defaultValue: "60", options: [
            "0": "Disabled",
            "30": "Every 30 Seconds",
            "60": "Every 1 Minute",
            "300": "Every 5 Minutes"
        ]
        input name: "txtEnable", type: "bool", title: "Enable Info logging", defaultValue: true
        input name: "logEnable", type: "bool", title: "Enable debug logging", defaultValue: true
    }
}

@Field static final Map INPUT_MAP = [
    0x01: "TV (ARC)",
    0x02: "HDMI 1",
    0x03: "HDMI 2",
    0x04: "HDMI 3",
    0x05: "HDMI 4",
    0x06: "HDMI 5",
    0x07: "HDMI 6",
    0x08: "Coax",
    0x09: "Optical",
    0x0A: "Analog 1",
    0x0B: "Analog 2",
    0x0C: "Phono",
    0x0D: "Bluetooth",
    0x0E: "Network"
]

@Field static final Map SURROUND_MAP = [
    0x01: "Dolby Surround",
    0x02: "DTS Neural:X",
    0x03: "Stereo 2.0",
    0x04: "Stereo 2.1",
    0x05: "All Stereo",
    0x06: "Native"
]

def installed() {
    log.info "JBL MA710 driver installed"
    initialize()
}

def updated() {
    log.info "JBL MA710 driver updated"
    unschedule()
    if (logEnable) runIn(1800, logsOff)
    initialize()
}

def logsOff() {
    log.warn "Debug logging disabled automatically"
    device.updateSetting("logEnable", [value: "false", type: "bool"])
}

def initialize() {
    disconnect()
    if (!ipAddress) {
        log.warn "IP Address not configured"
        return
    }
    try {
        logDebug "Connecting to ${ipAddress}:${port}..."
        interfaces.rawSocket.connect(ipAddress, (int) port, byteInterface: true)
        sendEvent(name: "networkStatus", value: "connecting")
        runIn(2, postConnectInit)
    } catch (Exception e) {
        log.error "Failed to connect to JBL MA710: ${e.message}"
        sendEvent(name: "networkStatus", value: "offline")
        runIn(15, initialize)
    }
}

def postConnectInit() {
    // 0x50 Initialization Request
    sendCommand(0x50, [0xF0])
    pauseExecution(200)
    refresh()

    int interval = pollInterval ? pollInterval.toInteger() : 60
    if (interval > 0) {
        runIn(interval, keepAlive)
    }
}

def disconnect() {
    try {
        interfaces.rawSocket.close()
    } catch (Exception ignored) {}
}

def keepAlive() {
    // 0x50 acts as a heartbeat without resetting the auto-standby timer
    sendCommand(0x50, [0xF0])
    int interval = pollInterval ? pollInterval.toInteger() : 60
    if (interval > 0) {
        runIn(interval, keepAlive)
    }
}

def sendHeartbeat() {
    // 0x51 Heartbeat (resets AVR auto-standby timer)
    sendCommand(0x51, [])
}

def refresh() {
    logDebug "Refreshing status..."
    sendCommand(0x00, [0xF0]) // Power
    pauseExecution(100)
    sendCommand(0x05, [0xF0]) // Input Source
    pauseExecution(100)
    sendCommand(0x06, [0xF0]) // Volume
    pauseExecution(100)
    sendCommand(0x07, [0xF0]) // Mute
    pauseExecution(100)
    sendCommand(0x08, [0xF0]) // Surround Mode
    pauseExecution(100)
    sendCommand(0x09, [0xF0]) // Party Mode
}

// --- Switch Capability ---
def on() {
    sendCommand(0x00, [0x01])
}

def off() {
    sendCommand(0x00, [0x00])
}

// --- AudioVolume Capability ---
def setVolume(volumeLevel) {
    int vol = Math.max(0, Math.min(99, volumeLevel.toInteger()))
    sendCommand(0x06, [vol])
}

def volumeUp() {
    int current = device.currentValue("volume") ?: 0
    int value = settings.volumeInterval.toInteger()
    setVolume(current + value)
}

def volumeDown() {
    int current = device.currentValue("volume") ?: 0
    int value = settings.volumeInterval.toInteger()
    setVolume(current - value)
}

def mute() {
    sendCommand(0x07, [0x01])
}

def unmute() {
    sendCommand(0x07, [0x00])
}

// --- Input & Surround Commands ---
def setInputSource(String sourceName) {
    setInputSourceByName(sourceName)
}

def setInputSourceByName(String sourceName) {
    def entry = INPUT_MAP.find { it.value.equalsIgnoreCase(sourceName) }
    if (entry) {
        sendCommand(0x05, [entry.key])
    } else {
        log.warn "Unknown input source: ${sourceName}"
    }
}

def setSurroundMode(String modeName) {
    def entry = SURROUND_MAP.find { it.value.equalsIgnoreCase(modeName) }
    if (entry) {
        sendCommand(0x08, [entry.key])
    } else {
        log.warn "Unknown surround mode: ${modeName}"
    }
}

def setPartyMode(String state) {
    int val = (state.toLowerCase() == "on") ? 0x01 : 0x00
    sendCommand(0x09, [val])
}

// --- Packet Builder & Sender ---
private void sendCommand(int cmdId, List<Integer> dataBytes) {
    // Format: <0x23><CmdID><DataLen><Data1...DataN><0x0D>
    List<Integer> packet = [0x23, cmdId, dataBytes.size()]
    packet.addAll(dataBytes)
    packet.add(0x0D)

    String hexString = packet.collect { String.format("%02X", it & 0xFF) }.join("")
    logDebug "TX: ${hexString}"
    try {
        interfaces.rawSocket.sendMessage(hexString)
    } catch (Exception e) {
        log.error "Socket send error: ${e.message}"
        sendEvent(name: "networkStatus", value: "offline")
        runIn(10, initialize)
    }
}

// --- Incoming Data Parser ---
def parse(String description) {
    logDebug "RX raw: ${description}"
    sendEvent(name: "networkStatus", value: "online")

    byte[] bytes = hubitat.helper.HexUtils.hexStringToByteArray(description)
    int idx = 0

    // Response format: <0x02><0x23><CmdID><RspCode><DataLen><Data1...DataN><0x0D>
    while (idx <= bytes.length - 6) {
        if ((bytes[idx] & 0xFF) == 0x02 && (bytes[idx + 1] & 0xFF) == 0x23) {
            int cmdId = bytes[idx + 2] & 0xFF
            int rspCode = bytes[idx + 3] & 0xFF
            int dataLen = bytes[idx + 4] & 0xFF

            int packetEnd = idx + 5 + dataLen
            if (packetEnd < bytes.length && (bytes[packetEnd] & 0xFF) == 0x0D) {
                List<Integer> data = []
                for (int i = 0; i < dataLen; i++) {
                    data.add(bytes[idx + 5 + i] & 0xFF)
                }
                handleResponse(cmdId, rspCode, data)
                idx = packetEnd + 1
                continue
            }
        }
        idx++
    }
}

private void handleResponse(int cmdId, int rspCode, List<Integer> data) {
    if (rspCode != 0x00) {
        log.warn "AVR returned error code 0x${String.format('%02X', rspCode)} for Cmd 0x${String.format('%02X', cmdId)}"
        return
    }

    switch (cmdId) {
        case 0x00: // Power / Standby
            if (data.size() >= 1) {
                String powerState = (data[0] == 0x01) ? "on" : "off"
                logInfo "$device.label power status: $powerState"
                sendEvent(name: "switch", value: powerState)
            }
            break
        case 0x05: // Input Source
            if (data.size() >= 1) {
                String inputName = INPUT_MAP[data[0]] ?: "Unknown (${data[0]})"
                logInfo "$device.label Input : $inputName"
                sendEvent(name: "mediaInputSource", value: inputName)
            }
            break
        case 0x06: // Master Volume (0-99)
            if (data.size() >= 1) {
                logInfo "$device.label volume : $data"
                sendEvent(name: "volume", value: data[0])
            }
            break
        case 0x07: // Mute Status
            if (data.size() >= 1) {
                String muteState = (data[0] == 0x01) ? "muted" : "unmuted"
                logInfo "$device.label status : $muteState"
                sendEvent(name: "mute", value: muteState)
            }
            break
        case 0x08: // Surround Mode
            if (data.size() >= 1) {
                String modeName = SURROUND_MAP[data[0]] ?: "Unknown (${data[0]})"
                logInfo "$device.label surrond mode : $modeName"
                sendEvent(name: "surroundMode", value: modeName)
            }
            break
        case 0x09: // Party Mode
            if (data.size() >= 1) {
                String partyState = (data[0] == 0x01) ? "on" : "off"
                logInfo "$device.label Party Mode : $partyState"
                sendEvent(name: "partyMode", value: partyState)
            }
            break
        case 0x50: // Initialized Report
            logDebug "AVR Initialized (Model ID: ${data})"
            break
    }
}

def socketStatus(String status) {
    logDebug "Socket status: ${status}"
    if (status.contains("error") || status.contains("closed")) {
        sendEvent(name: "networkStatus", value: "offline")
        runIn(15, initialize)
    }
}

private void logInfo(String msg) {
    if (txtEnable) log.info msg
}

private void logDebug(String msg) {
    if (logEnable) log.debug msg
}
