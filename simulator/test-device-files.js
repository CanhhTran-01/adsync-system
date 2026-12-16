export class MemoryDirectory {
  files = new Map();
  directories = new Map();

  async getDirectoryHandle(name, { create } = {}) {
    if (create && !this.directories.has(name)) this.directories.set(name, new MemoryDirectory());
    return this.directories.get(name) ?? missing();
  }

  async getFileHandle(name, { create } = {}) {
    if (create && !this.files.has(name)) this.files.set(name, new MemoryFile(this, name));
    return this.files.get(name) ?? missing();
  }

  async *values() {
    yield* this.files.values();
  }

  async removeEntry(name) {
    if (!this.files.delete(name)) missing();
  }
}

class MemoryFile {
  kind = "file";

  constructor(directory, name) {
    this.directory = directory;
    this.name = name;
    this.data = new File([], name);
  }

  async getFile() { return this.data; }

  async createWritable() {
    const contents = [];
    const stream = new WritableStream({
      write: chunk => { contents.push(chunk); },
      close: () => {
        if (this.failWrite) throw new DOMException("Simulated storage failure", "QuotaExceededError");
        this.data = new File(contents, this.name);
      },
    });
    stream.write = async chunk => {
      const writer = stream.getWriter();
      try { await writer.write(chunk); } finally { writer.releaseLock(); }
    };
    return stream;
  }

  async move(directory, name) {
    this.directory.files.delete(this.name);
    this.directory = directory;
    this.name = name;
    directory.files.set(name, this);
  }
}

function missing() {
  throw new DOMException("Missing file or directory", "NotFoundError");
}
