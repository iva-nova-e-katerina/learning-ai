#!/usr/bin/env python3
"""Простой тестовый скрипт."""

def greet(name: str) -> str:
    return f"Привет, {name}! 👋"

def add(a: int, b: int) -> int:
    return a + b

if __name__ == "__main__":
    print(greet("Катя"))
    print(f"2 + 3 = {add(2, 3)}")
