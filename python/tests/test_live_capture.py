import pytest

from wsjtzui.live_capture import (
    SAMPLE_RATE_HZ,
    next_slot_boundary,
    period_seconds_for_mode,
    samples_for_period,
)


def test_period_seconds_for_known_modes():
    assert period_seconds_for_mode("FT8") == 15.0
    assert period_seconds_for_mode("FT4") == 7.5


def test_period_seconds_rejects_unknown_mode():
    with pytest.raises(ValueError):
        period_seconds_for_mode("FT2")


def test_next_slot_boundary_rounds_up_to_the_next_multiple():
    assert next_slot_boundary(0.0, 15.0) == 0.0
    assert next_slot_boundary(1.0, 15.0) == 15.0
    assert next_slot_boundary(14.999, 15.0) == 15.0
    assert next_slot_boundary(15.0, 15.0) == 15.0
    assert next_slot_boundary(100.0, 7.5) == 105.0


def test_samples_for_period_matches_sample_rate():
    assert samples_for_period(15.0, sample_rate=12000) == 15 * 12000
    assert samples_for_period(7.5, sample_rate=12000) == 7.5 * 12000
    assert samples_for_period(15.0) == 15 * SAMPLE_RATE_HZ


def test_ring_buffer_snapshot_pads_with_silence_when_not_enough_data():
    from wsjtzui.live_capture import _RingBuffer

    ring = _RingBuffer(max_bytes=1000)
    ring.append(b"\x01\x02\x03\x04")

    snapshot = ring.snapshot_last(10)

    assert len(snapshot) == 10
    assert snapshot[-4:] == b"\x01\x02\x03\x04"
    assert snapshot[:6] == b"\x00" * 6


def test_ring_buffer_snapshot_returns_most_recent_bytes_when_full():
    from wsjtzui.live_capture import _RingBuffer

    ring = _RingBuffer(max_bytes=1000)
    ring.append(bytes(range(10)))

    snapshot = ring.snapshot_last(4)

    assert snapshot == bytes([6, 7, 8, 9])


def test_ring_buffer_discards_oldest_bytes_beyond_max_bytes():
    from wsjtzui.live_capture import _RingBuffer

    ring = _RingBuffer(max_bytes=5)
    ring.append(bytes(range(10)))

    snapshot = ring.snapshot_last(5)

    assert snapshot == bytes([5, 6, 7, 8, 9])
