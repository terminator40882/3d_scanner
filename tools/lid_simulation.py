"""Synthetic planar scale check. All lengths in mm, image coordinates in pixels."""
from math import cos, sin, radians, hypot
from itertools import product

WIDTH, DEPTH = 312.6, 221.2
DISTANCE = 450
FOCAL = 3000 * DISTANCE / WIDTH  # Centre width spans 3000 px in every view.


def project(x, y, angle):
    scale = FOCAL / (DISTANCE + y * sin(angle))
    return x * scale, y * cos(angle) * scale


def line(p, q, shift):
    # Unit normal pointing into the projected rectangle.
    dx, dy = q[0] - p[0], q[1] - p[1]
    length = hypot(dx, dy)
    a, b = -dy / length, dx / length
    return a, b, -a * p[0] - b * p[1] - shift


def intersect(first, second):
    a, b, c = first
    d, e, f = second
    return (b*f - c*e) / (a*e - b*d), (c*d - a*f) / (a*e - b*d)


def rectify(corners):
    # Solve the eight linear constraints for the image-to-lid homography.
    rows = []
    for (u, v), (x, y) in zip(corners, lid):
        rows.append([u, v, 1, 0, 0, 0, -u*x, -v*x, x])
        rows.append([0, 0, 0, u, v, 1, -u*y, -v*y, y])
    for i in range(8):
        k = max(range(i, 8), key=lambda j: abs(rows[j][i]))
        rows[i], rows[k] = rows[k], rows[i]
        rows[i] = [v / rows[i][i] for v in rows[i]]
        for j in range(8):
            if j != i:
                rows[j] = [v - rows[j][i]*w for v, w in zip(rows[j], rows[i])]
    a, b, c, d, e, f, g, h = [row[-1] for row in rows]

    def apply(u, v):
        z = g*u + h*v + 1
        return (a*u + b*v + c) / z, (d*u + e*v + f) / z

    return apply


lid = [(sx*WIDTH/2, sy*DEPTH/2) for sx, sy in [(-1,-1),(1,-1),(1,1),(-1,1)]]


def error(angle, shifts):
    pixels = [project(x, y, angle) for x, y in lid]
    edges = [line(pixels[i], pixels[(i+1)%4], shifts[i]) for i in range(4)]
    transform = rectify([intersect(edges[i-1], edges[i]) for i in range(4)])
    deviations = []
    for x, y in [(50, 0), (0, 50)]:
        p = transform(*project(x, y, angle))
        q = transform(*project(-x, -y, angle))
        deviations.append(abs(hypot(p[0]-q[0], p[1]-q[1]) - 100))
    return max(deviations)


if __name__ == "__main__":
    for degrees in (0, 30, 45, 60):
        angle = radians(degrees)
        assert error(angle, [0]*4) < 1e-8
        for offset in (1, 3):
            worst = max(error(angle, s) for s in product((-offset, offset), repeat=4))
            print(f"{degrees} deg, +/-{offset} px, max tested error per 100 mm: {worst:.3f} mm")
