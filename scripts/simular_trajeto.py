#!/usr/bin/env python3
"""Move o GPS do emulador Android em linha reta para o norte, passando por um ponto."""
import argparse
import pathlib
import socket
import time

METERS_PER_DEGREE = 111_195.0

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--lat", type=float, required=True)
parser.add_argument("--lon", type=float, required=True)
parser.add_argument("--kmh", type=float, default=60)
parser.add_argument("--antes", type=float, default=800, help="metros percorridos antes do ponto")
parser.add_argument("--depois", type=float, default=200, help="metros percorridos depois do ponto")
parser.add_argument("--porta", type=int, default=5554, help="porta do console do emulador")
args = parser.parse_args()

token = (pathlib.Path.home() / ".emulator_console_auth_token").read_text().strip()
speed = args.kmh / 3.6

with socket.create_connection(("localhost", args.porta), timeout=5) as console:
    console.sendall(f"auth {token}\n".encode())
    start = time.monotonic()
    while (position := (time.monotonic() - start) * speed - args.antes) < args.depois:
        latitude = args.lat + position / METERS_PER_DEGREE
        # O console espera longitude antes de latitude e a velocidade em nós.
        console.sendall(f"geo fix {args.lon} {latitude:.7f} 0 10 {speed * 1.94384:.2f}\n".encode())
        time.sleep(1)
