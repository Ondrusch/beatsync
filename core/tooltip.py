"""Tooltip leve e estilizado para widgets Tkinter / CustomTkinter."""

from __future__ import annotations

import tkinter as tk
from typing import Any, Optional

import customtkinter as ctk


class ToolTip:
    """Exibe uma caixa de explicação discreta ao passar o mouse sobre um widget."""

    def __init__(self, widget: Any, text: str, delay_ms: int = 350, wraplength: int = 300) -> None:
        self._widget = widget
        self._text = text
        self._delay_ms = delay_ms
        self._wraplength = wraplength
        self._tip_window: Optional[tk.Toplevel] = None
        self._after_id: Optional[str] = None
        self._bind_recursive(widget)

    def _bind_recursive(self, widget: Any) -> None:
        try:
            widget.bind("<Enter>", self._on_enter, add="+")
            widget.bind("<Leave>", self._on_leave, add="+")
            widget.bind("<ButtonPress>", self._on_leave, add="+")
            widget.bind("<Destroy>", self._on_destroy, add="+")
        except Exception:
            return
        try:
            for child in widget.winfo_children():
                self._bind_recursive(child)
        except Exception:
            pass

    def _on_enter(self, _event: Any = None) -> None:
        self._cancel_scheduled()
        try:
            self._after_id = self._widget.after(self._delay_ms, self._show)
        except tk.TclError:
            pass

    def _on_leave(self, _event: Any = None) -> None:
        self._cancel_scheduled()
        self._hide()

    def _on_destroy(self, _event: Any = None) -> None:
        self._cancel_scheduled()
        self._hide()

    def _cancel_scheduled(self) -> None:
        if self._after_id is not None:
            try:
                self._widget.after_cancel(self._after_id)
            except tk.TclError:
                pass
            self._after_id = None

    def _show(self) -> None:
        self._after_id = None
        if self._tip_window is not None or not self._text:
            return
        try:
            if not self._widget.winfo_exists() or not self._widget.winfo_viewable():
                return
            is_dark = ctk.get_appearance_mode().lower() == "dark"
            bg = "#202225" if is_dark else "#ffffff"
            fg = "#f2f3f5" if is_dark else "#1e1f22"
            border = "#1DB954"

            tw = tk.Toplevel(self._widget)
            tw.wm_overrideredirect(True)
            try:
                tw.wm_attributes("-topmost", True)
            except tk.TclError:
                pass

            frame = tk.Frame(tw, bg=border, bd=0, padx=1, pady=1)
            frame.pack(fill="both", expand=True)

            label = tk.Label(
                frame,
                text=self._text,
                justify="left",
                bg=bg,
                fg=fg,
                relief="flat",
                padx=10,
                pady=6,
                wraplength=self._wraplength,
                font=("Segoe UI", 9),
            )
            label.pack()

            tw.update_idletasks()
            tip_w = tw.winfo_reqwidth()
            tip_h = tw.winfo_reqheight()
            screen_w = self._widget.winfo_screenwidth()
            screen_h = self._widget.winfo_screenheight()

            x = self._widget.winfo_rootx() + (self._widget.winfo_width() // 2) - (tip_w // 2)
            y = self._widget.winfo_rooty() + self._widget.winfo_height() + 8

            if x + tip_w > screen_w - 12:
                x = screen_w - tip_w - 12
            if x < 12:
                x = 12
            if y + tip_h > screen_h - 12:
                y = self._widget.winfo_rooty() - tip_h - 8

            tw.wm_geometry(f"+{int(x)}+{int(y)}")
            self._tip_window = tw
        except tk.TclError:
            self._hide()

    def _hide(self) -> None:
        if self._tip_window is not None:
            try:
                self._tip_window.destroy()
            except tk.TclError:
                pass
            self._tip_window = None


def add_tooltip(widget: Any, text: str, delay_ms: int = 350) -> ToolTip:
    """Helper rápido para anexar um tooltip a qualquer widget."""
    return ToolTip(widget, text, delay_ms=delay_ms)
