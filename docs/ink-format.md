# Ink format

Every later version of the app must read every format listed here. A new format gets a new version number.

Unit: 1/100 mm. Positions are content coordinates, which never move when a page is resized.

## Version 1

| Part | Encoding |
| --- | --- |
| Version | 1 byte, value 1 |
| Number of points | unsigned variable-length integer |
| Each point: x, y, thickness | three signed variable-length integers, each the difference to the previous point. The first point is the difference to (0, 0, 0). |

- **Unsigned variable-length integer:** 7 bits per byte, lowest bits first. The highest bit of a byte says that another byte follows.
- **Signed:** zigzag first: 0, -1, 1, -2, 2 become 0, 1, 2, 3, 4.
- Pressure is not stored. Thickness is what came out of it when the stroke was drawn.

Example: the points (500, 1000, 45), (505, 994, 46), (495, 994, 40) are

```
01 03 e8 07 d0 0f 5a 0a 0b 02 13 00 0b
```

## From points to shape

`InkOutline` in `core/domain` is the only code that turns points into a shape: a quadratic B-spline through the middles between neighbouring points, starting at the first and ending at the last point, with round ends. The thickness follows the same curve.
