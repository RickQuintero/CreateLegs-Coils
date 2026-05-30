#version 150

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

layout(location = 0) in vec3 Position;

out vec3 blockLocalPos;

void main() {
    blockLocalPos = Position;
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
}
