# SPDX-License-Identifier: GPL-3.0-or-later
"""Private, offline Cycles session. Only the parent supplies scene data and frame requests."""
import math
import pathlib
import struct
import sys

import bpy
import numpy as np
from mathutils import Vector


def reply(message):
    print("ARWANA1 " + message, flush=True)


def rgb(value):
    return tuple(((value >> i & 255) / 255.) ** 2.2 for i in (16, 8, 0))


def read(file, fmt):
    return struct.unpack(">" + fmt, file.read(struct.calcsize(">" + fmt)))


def array(file, count, kind="f"):
    return np.frombuffer(file.read(count * 4), ">" + kind).astype(kind)


def select_device(use_gpu):
    if use_gpu:
        prefs = bpy.context.preferences.addons["cycles"].preferences
        for backend in ("OPTIX", "CUDA", "HIP", "ONEAPI"):
            try:
                prefs.compute_device_type = backend
                devices = prefs.get_devices_for_type(backend)
                active = next((d for d in devices if d.type == backend), None)
                if active is not None:
                    for d in devices:
                        d.use = (d.id == active.id)
                    return "GPU"
            except (TypeError, ValueError, RuntimeError):
                continue
    return "CPU"


def attach(data, position=(0, 0, 0)):
    obj = bpy.data.objects.new(data.name, data)
    scene.collection.objects.link(obj)
    obj.location = position
    return obj


def surface(file):
    color, texture, gloss, opacity, mirror, power, window = read(file, "IIff?f?")
    mat = bpy.data.materials.new("Surface")
    mat.use_nodes = True
    nodes = mat.node_tree.nodes
    link = mat.node_tree.links.new
    shader = nodes.get("Principled BSDF")
    pins = shader.inputs
    tint = rgb(color)
    pins["Base Color"].default_value = (*tint, 1)
    pins["Roughness"].default_value = max(.12, min(.83, (2 / (gloss + 2)) ** .38))
    if texture:
        tex = nodes.new("ShaderNodeTexImage")
        tex.image = bpy.data.images.load(str(root / f"{texture}.png"), check_existing=True)
        link(tex.outputs["Color"], pins["Base Color"])
        link(tex.outputs["Alpha"], pins["Alpha"])
    if mirror:
        pins["Base Color"].default_value = (.96, .96, .96, 1)
        pins["Roughness"].default_value = .012
        pins["Metallic"].default_value = 1
    elif window or (opacity < .995 and not texture):
        # Thin panes let daylight through without requiring expensive glass caustics.
        pins["Roughness"].default_value = .035
        if window:
            pins["Base Color"].default_value = (.93, .97, 1., 1.)
            pins["Metallic"].default_value = 1
            fresnel = nodes.new("ShaderNodeFresnel")
            clear = nodes.new("ShaderNodeBsdfTransparent")
            mix = nodes.new("ShaderNodeMixShader")
            link(fresnel.outputs[0], mix.inputs[0])
            link(clear.outputs[0], mix.inputs[1])
            link(shader.outputs[0], mix.inputs[2])
            link(mix.outputs[0], nodes.get("Material Output").inputs["Surface"])
        else:
            pins["Transmission Weight"].default_value = 1 - opacity
            pins["Alpha"].default_value = max(.08, opacity)
    if power:
        pins["Emission Color"].default_value = (*tint, 1)
        pins["Emission Strength"].default_value = power * 18
    return mat


def geometry(file, materials):
    index, count, loops, normal, uv = read(file, "III??")
    xyz = array(file, count * 3)
    faces = array(file, loops, "i")
    mesh = bpy.data.meshes.new("Mesh")
    if loops % 3 or faces.min() < 0 or faces.max() >= count or not np.isfinite(xyz).all():
        raise ValueError("Invalid triangle data")
    mesh.from_pydata(xyz.reshape((-1, 3)).tolist(), [], faces.reshape((-1, 3)).tolist(), shade_flat=False)
    mesh.validate(verbose=False)
    if normal:
        normals = array(file, count * 3).reshape((-1, 3))
        if np.isfinite(normals).all():
            mesh.polygons.foreach_set("use_smooth", np.ones(len(mesh.polygons), dtype=np.bool_))
            mesh.normals_split_custom_set_from_vertices(normals)
    if uv:
        coords = array(file, count * 2).reshape((-1, 2))
        layer = mesh.uv_layers.new()
        layer.uv.foreach_set("vector", coords[[loop.vertex_index for loop in mesh.loops]].ravel())
    mesh.materials.append(materials[index])
    attach(mesh)


def load_room():
    materials = []
    with (root / "room.bin").open("rb") as file:
        magic, sky, tint, offset = read(file, "IIIf")
        if magic != 0x41525701:
            raise ValueError("Incompatible room data")
        while True:
            kind, = read(file, "B")
            if kind == 0:
                break
            if kind == 1:
                x, y, z, color, radius, power = read(file, "fffIff")
                light = bpy.data.lights.new("Lamp", "POINT")
                light.energy = power
                light.color = tuple(c * t for c, t in zip(rgb(color), rgb(tint)))
                light.shadow_soft_size = max(.003, radius)
                attach(light, (x, y, z))
            elif kind == 2:
                materials.append(surface(file))
            elif kind == 3:
                geometry(file, materials)
            else:
                raise ValueError("Unexpected geometry record")
    world = bpy.data.worlds.new("Sky")
    scene.world = world
    world.use_nodes = True
    nodes = world.node_tree.nodes
    bg = nodes.get("Background")
    bg.inputs["Color"].default_value = (*rgb(sky), 1)
    if (root / "sky.img").exists():
        env = nodes.new("ShaderNodeTexEnvironment")
        env.image = bpy.data.images.load(str(root / "sky.img"))
        mapping = nodes.new("ShaderNodeMapping")
        mapping.inputs["Rotation"].default_value[2] = math.tau * offset
        link = world.node_tree.links.new
        link(nodes.new("ShaderNodeTexCoord").outputs["Generated"], mapping.inputs[0])
        link(mapping.outputs[0], env.inputs["Vector"])
        link(env.outputs["Color"], bg.inputs["Color"])
    sun = attach(bpy.data.lights.new("Sun", "SUN"))
    sun.data.angle = math.radians(1.5)
    return bg, sun


# Samples, bounce limit, adaptive threshold, minimum adaptive samples, denoise.
# Motion profiles are never used for exported photos or movie frames.
PROFILES = {
    "motion": (1, 3, 0, 0, False),
    "detail": (2, 5, 0, 0, True),
    "draft": (3, 5, 0, 0, True),
    "still": (32, 6, .05, 4, True),
    "low": (4, 3, 0, 0, True),
    "medium": (16, 5, .065, 4, True),
    "high": (48, 7, .028, 8, True),
    "final": (128, 8, .012, 12, True),
}


def render(request):
    number, width, height, mode, lens, *values = request.split()
    x, y, z, yaw, pitch, fov, sx, sy, sz, clip = map(float, values)
    camera.location = (x / 100, -y / 100, z / 100)
    camera.rotation_euler = (math.pi / 2 - pitch, 0, math.pi - yaw)
    cam = camera.data
    cam.clip_start = clip / 100
    cam.clip_end = 20000
    cam.type = "PANO" if lens in ("FISHEYE", "SPHERICAL") else "PERSP"
    cam.dof.use_dof = lens == "NORMAL"
    cam.dof.focus_distance = 2.5
    cam.dof.aperture_fstop = 8
    cam.sensor_fit = "HORIZONTAL"
    cam.lens = cam.sensor_width / (2 * math.tan(fov / 2))
    if cam.type == "PANO":
        cam.panorama_type = "EQUIRECTANGULAR" if lens == "SPHERICAL" else "FISHEYE_EQUIDISTANT"
        cam.fisheye_fov = math.pi
    sun.rotation_euler = Vector((sx, -sz, sy)).to_track_quat("Z", "Y").to_euler()
    sun.data.energy = max(0, sy) ** .55 * 4.2
    sun.data.color = (1, .63 + .32 * max(0, sy), .38 + .52 * max(0, sy))
    sky.inputs["Strength"].default_value = .012 + 1.15 * max(0, sy + .065) ** .48
    scene.render.resolution_x, scene.render.resolution_y = int(width), int(height)
    settings = scene.cycles
    samples, bounces, threshold, minimum, denoise = PROFILES[mode]
    settings.samples = samples
    settings.max_bounces = bounces
    settings.use_denoising = denoise
    settings.use_adaptive_sampling = threshold > 0
    settings.adaptive_threshold = threshold
    settings.adaptive_min_samples = minimum
    if "FINISHED" not in bpy.ops.render.render():
        raise RuntimeError("Incomplete render")
    try:
        reply("SAVING")
        bpy.data.images["Render Result"].save_render(str(root / "frame.png"), scene=scene)
    except (OSError, RuntimeError) as exc:
        reply("STORAGE " + " ".join(str(exc).splitlines()))
        raise
    reply("FRAME " + number)


if bpy.app.version[:2] != (5, 3):
    raise RuntimeError("Arwana requires the matching Blender 5.3 runtime")

root = pathlib.Path(__file__).parent
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
scene.render.engine = "CYCLES"
scene.cycles.device = select_device(sys.argv[-1] == "auto")
reply("DEVICE " + scene.cycles.device)
scene.render.use_persistent_data = True
scene.render.resolution_percentage = 100
scene.render.image_settings.file_format = "PNG"
scene.render.image_settings.color_mode = "RGB"
scene.render.image_settings.compression = 12
scene.view_settings.view_transform = "AgX"
scene.cycles.denoiser = "OPENIMAGEDENOISE"
scene.cycles.seed = 17
scene.cycles.use_animated_seed = False
scene.cycles.sample_clamp_indirect = 8
scene.cycles.transparent_max_bounces = 16
sky, sun = load_room()
camera = attach(bpy.data.cameras.new("View"))
scene.camera = camera
reply("READY")
for line in sys.stdin:
    if line.strip() == "QUIT":
        break
    render(line)
