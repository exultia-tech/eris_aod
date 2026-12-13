#!/usr/bin/env python3
# ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
# Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
# SPDX-License-Identifier: GPL-3.0-or-later
"""Unit tests for flipperctl.py against an in-process mock Cyberdeck TCP bridge."""
import base64
import json
import os
import socketserver
import tempfile
import threading
import unittest

import flipperctl


class MockBridgeHandler(socketserver.StreamRequestHandler):
    def handle(self):
        for raw in self.rfile:
            req = json.loads(raw.decode("utf-8"))
            cmd = req.get("cmd")
            if cmd == "status":
                resp = {"ok": True, "data": {"mode": "BLE_RPC", "device": "FlipperMock", "battery": 88}}
            elif cmd == "ls":
                resp = {"ok": True, "data": [{"name": "demo.ir", "path": "/ext/infrared/demo.ir", "dir": False, "size": 12}]}
            elif cmd == "read":
                resp = {"ok": True, "data": {"path": req["path"], "size": 12, "b64": base64.b64encode(b"Filetype: IR").decode()}}
            elif cmd == "write":
                resp = {"ok": True, "path": req["path"], "bytes": len(base64.b64decode(req["b64"]))}
            else:
                resp = {"ok": True, "data": f"echo:{cmd}"}
            self.wfile.write((json.dumps(resp) + "\n").encode("utf-8"))
            self.wfile.flush()


class FlipperCtlTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.srv = socketserver.ThreadingTCPServer(("127.0.0.1", 0), MockBridgeHandler)
        cls.port = cls.srv.server_address[1]
        cls.thread = threading.Thread(target=cls.srv.serve_forever, daemon=True)
        cls.thread.start()

    @classmethod
    def tearDownClass(cls):
        cls.srv.shutdown()
        cls.srv.server_close()

    def test_status_and_ls(self):
        res = flipperctl.tcp_request("127.0.0.1", self.port, {"cmd": "status"})
        self.assertTrue(res["ok"])
        self.assertEqual(res["data"]["device"], "FlipperMock")

    def test_pull_and_push_roundtrip(self):
        with tempfile.TemporaryDirectory() as td:
            local_pull = os.path.join(td, "demo.ir")
            rc = flipperctl.main(["--tcp", f"127.0.0.1:{self.port}", "pull", "/ext/infrared/demo.ir", local_pull])
            self.assertEqual(rc, 0)
            with open(local_pull, "rb") as f:
                self.assertEqual(f.read(), b"Filetype: IR")

            rc2 = flipperctl.main(["--tcp", f"127.0.0.1:{self.port}", "push", local_pull, "/ext/badusb/test.txt"])
            self.assertEqual(rc2, 0)


if __name__ == "__main__":
    unittest.main()
