from enum import Enum


class TravelMode(str, Enum):
    car = "car"
    train = "train"
    flight = "flight"
    mixed = "mixed"
