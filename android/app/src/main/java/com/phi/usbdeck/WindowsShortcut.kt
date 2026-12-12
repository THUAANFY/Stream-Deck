package com.phi.usbdeck

enum class WindowsShortcut(val actionId: String, val label: String, val keys: String) {
    TAB_PREVIOUS("tab_previous", "Tab trước", "Ctrl + Shift + Tab"),
    TAB_NEXT("tab_next", "Tab kế", "Ctrl + Tab"),
    SWITCH_WINDOW("switch_window", "Đổi cửa sổ", "Alt + Tab"),
    TASK_VIEW("task_view", "Task View", "Win + Tab"),
    SHOW_DESKTOP("show_desktop", "Hiện desktop", "Win + D")
}
