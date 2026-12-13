"""Trusted test fixture copied into the same Python sandbox as a submission."""
import errno
import os
from pathlib import Path
import socket


def check_network():
    # Linux IFF_UP and IFF_LOOPBACK. A tunnel device can exist while down.
    flags = {name: int(Path('/sys/class/net', name, 'flags').read_text(), 0)
             for _, name in socket.if_nameindex()}
    if not any(value & 0x8 for value in flags.values()):
        raise AssertionError(f'No loopback interface detected: {flags}')
    for name, value in flags.items():
        if value & 0x1 and not value & 0x8:
            raise AssertionError(f'Active non-loopback interface {name}, flags={value:#x}')

    # UDP connect selects a route without sending a datagram. Use numeric
    # documentation addresses to avoid DNS and check both protocol families.
    for family, address in [(socket.AF_INET, '192.0.2.1'), (socket.AF_INET6, '2001:db8::1')]:
        try:
            with socket.socket(family, socket.SOCK_DGRAM) as probe:
                probe.connect((address, 9))
        except OSError as error:
            if error.errno in (errno.ENETUNREACH, errno.EHOSTUNREACH):
                continue
            if family == socket.AF_INET6 and error.errno in (errno.EAFNOSUPPORT, errno.EADDRNOTAVAIL):
                continue
            raise
        raise AssertionError(f'Unexpected route to {address}, interface flags: {flags}')


def solve(a, b):
    assert os.getuid() != 0
    assert not os.path.exists('/var/run/docker.sock')
    assert 'PRACTICE_KEY' not in os.environ
    check_network()
    return a + b
