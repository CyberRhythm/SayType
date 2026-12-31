use tauri::WebviewWindow;

/// Configures the Floating Orb window so clicking it NEVER steals focus from
/// the user's active app (Telegram, Word, Browser, VS Code, etc.).
pub fn make_window_non_activating(window: &WebviewWindow) {
    #[cfg(target_os = "windows")]
    {
        use windows_sys::Win32::Foundation::HWND;
        use windows_sys::Win32::UI::WindowsAndMessaging::{
            GetWindowLongW, SetWindowLongW, SetWindowPos, GWL_EXSTYLE, SWP_FRAMECHANGED,
            SWP_NOACTIVATE, SWP_NOMOVE, SWP_NOSIZE, SWP_NOZORDER, WS_EX_NOACTIVATE,
            WS_EX_TOOLWINDOW,
        };
        if let Ok(hwnd) = window.hwnd() {
            unsafe {
                let h = hwnd.0 as HWND;
                let ex = GetWindowLongW(h, GWL_EXSTYLE);
                let new_ex = ex | (WS_EX_NOACTIVATE as i32) | (WS_EX_TOOLWINDOW as i32);
                SetWindowLongW(h, GWL_EXSTYLE, new_ex);
                SetWindowPos(
                    h,
                    std::ptr::null_mut(),
                    0,
                    0,
                    0,
                    0,
                    SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE | SWP_FRAMECHANGED,
                );
            }
        }
    }
    #[cfg(not(target_os = "windows"))]
    {
        let _ = window;
    }
}

/// Injects UTF-8 text (full Persian, Arabic, English, punctuation, emojis)
/// directly at the active cursor without locking the physical keyboard or overwriting clipboard.
pub fn type_unicode_text(text: &str) {
    if text.is_empty() {
        return;
    }

    #[cfg(target_os = "windows")]
    {
        use std::mem::size_of;
        use windows_sys::Win32::UI::Input::KeyboardAndMouse::{
            SendInput, INPUT, INPUT_0, INPUT_KEYBOARD, KEYBDINPUT, KEYEVENTF_KEYUP,
            KEYEVENTF_UNICODE,
        };

        let utf16: Vec<u16> = text.encode_utf16().collect();
        let mut inputs: Vec<INPUT> = Vec::with_capacity(utf16.len() * 2);

        for code in utf16 {
            if code == b'\r' as u16 {
                continue;
            }
            if code == b'\n' as u16 {
                // Virtual-Key Return for clean newlines
                let down = INPUT {
                    r#type: INPUT_KEYBOARD,
                    Anonymous: INPUT_0 {
                        ki: KEYBDINPUT {
                            wVk: 0x0D,
                            wScan: 0,
                            dwFlags: 0,
                            time: 0,
                            dwExtraInfo: 0,
                        },
                    },
                };
                let up = INPUT {
                    r#type: INPUT_KEYBOARD,
                    Anonymous: INPUT_0 {
                        ki: KEYBDINPUT {
                            wVk: 0x0D,
                            wScan: 0,
                            dwFlags: KEYEVENTF_KEYUP,
                            time: 0,
                            dwExtraInfo: 0,
                        },
                    },
                };
                inputs.push(down);
                inputs.push(up);
                continue;
            }

            let down = INPUT {
                r#type: INPUT_KEYBOARD,
                Anonymous: INPUT_0 {
                    ki: KEYBDINPUT {
                        wVk: 0,
                        wScan: code,
                        dwFlags: KEYEVENTF_UNICODE,
                        time: 0,
                        dwExtraInfo: 0,
                    },
                },
            };
            let up = INPUT {
                r#type: INPUT_KEYBOARD,
                Anonymous: INPUT_0 {
                    ki: KEYBDINPUT {
                        wVk: 0,
                        wScan: code,
                        dwFlags: KEYEVENTF_UNICODE | KEYEVENTF_KEYUP,
                        time: 0,
                        dwExtraInfo: 0,
                    },
                },
            };
            inputs.push(down);
            inputs.push(up);
        }

        if !inputs.is_empty() {
            unsafe {
                SendInput(inputs.len() as u32, inputs.as_ptr(), size_of::<INPUT>() as i32);
            }
        }
    }

    #[cfg(target_os = "macos")]
    {
        use std::io::Write;
        use std::process::{Command, Stdio};
        let old_clip = Command::new("pbpaste").output().ok().map(|o| o.stdout);
        if let Ok(mut child) = Command::new("pbcopy").stdin(Stdio::piped()).spawn() {
            if let Some(mut stdin) = child.stdin.take() {
                let _ = stdin.write_all(text.as_bytes());
            }
            let _ = child.wait();
        }
        let _ = Command::new("osascript")
            .args(["-e", "tell application \"System Events\" to keystroke \"v\" using command down"])
            .status();
        std::thread::sleep(std::time::Duration::from_millis(60));
        if let Some(prev) = old_clip {
            if let Ok(mut child) = Command::new("pbcopy").stdin(Stdio::piped()).spawn() {
                if let Some(mut stdin) = child.stdin.take() {
                    let _ = stdin.write_all(&prev);
                }
                let _ = child.wait();
            }
        }
    }

    #[cfg(target_os = "linux")]
    {
        use std::process::Command;
        let ok = Command::new("wtype").arg(text).status().map(|s| s.success()).unwrap_or(false);
        if !ok {
            let _ = Command::new("xdotool")
                .args(["type", "--clearmodifiers", "--delay", "0", text])
                .status();
        }
    }
}