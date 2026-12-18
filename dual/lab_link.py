"""Relé de laboratorio. Corta únicamente la conexión TLS del ensayo sin tocar otras sesiones ADB."""
import select
import socket
import threading


class LabLink:
    def __init__(self):
        self.listener = socket.create_server(("127.0.0.1", 0))
        self.port = f"tcp:{self.listener.getsockname()[1]}"
        self.hold = threading.Event()
        self.drop = threading.Event()
        self.done = threading.Event()
        threading.Thread(target=self.worker, daemon=True).start()

    def worker(self):
        while True:
            client, _ = self.listener.accept()
            with client, socket.create_connection(("127.0.0.1", 8766)) as server:
                try:
                    while not self.drop.is_set():
                        if self.hold.wait(.002):
                            self.drop.wait(.02)
                            continue
                        for src in select.select([client, server], [], [], .02)[0]:
                            data = src.recv(65536)
                            if not data:
                                return
                            (server if src is client else client).sendall(data)
                except OSError:
                    pass
            self.done.set()
            self.hold.clear()
            self.drop.clear()

    def cut(self):
        self.done.clear()
        self.drop.set()
        if not self.done.wait(2):
            raise TimeoutError("corte de laboratorio")
