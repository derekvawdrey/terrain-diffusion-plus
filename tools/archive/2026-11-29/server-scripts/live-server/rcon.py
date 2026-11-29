#!/usr/bin/env python3
"""Minimal Minecraft RCON client: rcon.py [--port P] [--password W] <command...>  (prints the reply)."""
import argparse, socket, struct, sys, time

def packet(sock, req_id, kind, body):
    data = struct.pack('<ii', req_id, kind) + body.encode('utf-8') + b'\x00\x00'
    sock.sendall(struct.pack('<i', len(data)) + data)

def read(sock):
    head = b''
    while len(head) < 4:
        chunk = sock.recv(4 - len(head))
        if not chunk: raise ConnectionError('closed')
        head += chunk
    n = struct.unpack('<i', head)[0]
    data = b''
    while len(data) < n:
        chunk = sock.recv(n - len(data))
        if not chunk: raise ConnectionError('closed')
        data += chunk
    req_id, kind = struct.unpack('<ii', data[:8])
    return req_id, data[8:-2].decode('utf-8', 'replace')

def run(command, port=25599, password='td-wonders-dev', host='127.0.0.1', timeout=600):
    with socket.create_connection((host, port), timeout=timeout) as s:
        packet(s, 1, 3, password)
        rid, _ = read(s)
        if rid == -1: raise PermissionError('bad rcon password')
        packet(s, 2, 2, command)
        out = read(s)[1]
        # The server splits a long reply into 4096-byte packets: collect the rest (a long inhabitant list was cut off).
        s.settimeout(0.3)
        try:
            while True:
                rid, body = read(s)
                if rid != 2: break
                out += body
        except (socket.timeout, TimeoutError, ConnectionError):
            pass
        return out

if __name__ == '__main__':
    ap = argparse.ArgumentParser()
    ap.add_argument('--port', type=int, default=25599); ap.add_argument('--password', default='td-wonders-dev')
    ap.add_argument('--wait', type=float, default=0, help='retry connecting for this many seconds')
    ap.add_argument('command', nargs='+')
    a = ap.parse_args()
    end = time.time() + a.wait
    while True:
        try:
            print(run(' '.join(a.command), a.port, a.password)); break
        except (ConnectionRefusedError, OSError):
            if time.time() > end: raise
            time.sleep(2)
