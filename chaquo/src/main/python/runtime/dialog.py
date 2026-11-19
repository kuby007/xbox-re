# Same adapter API as FongMi TV's runtime.dialog.DialogAdapter.
#
# TV's adapter forwards to a Java dialog host (com.github.catvod.utils.Dialog,
# which in turn needs an App-registered dialog handler). This fork's App has no
# such handler yet, so calls fail explicitly - mirroring the JS engine's Host
# dialog default ("Dialog requires a compatible App") - instead of silently
# doing nothing. close() stays a safe no-op so destroy paths can call it
# unconditionally.


class DialogAdapter:
    def __init__(self):
        self._closed = False

    def __call__(self, options, callback=None):
        if not isinstance(options, dict):
            raise TypeError("Dialog options must be a dict")
        if callback is not None and not callable(callback):
            raise TypeError("Dialog callback must be callable")
        if self._closed:
            raise RuntimeError("Dialog owner is closed")
        raise RuntimeError("Dialog requires a compatible App")

    def close(self):
        self._closed = True
