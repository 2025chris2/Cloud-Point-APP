export interface Command {
  id: string;
  label: string;
  execute: () => Promise<void> | void;
  undo: () => Promise<void> | void;
}

class CommandNode {
  command: Command;
  prev: CommandNode | null = null;
  next: CommandNode | null = null;

  constructor(command: Command) {
    this.command = command;
  }
}

export class CommandHistory {
  private head: CommandNode | null = null;
  private tail: CommandNode | null = null;
  private current: CommandNode | null = null;
  private size = 0;

  constructor(private readonly maxSteps: number = 50) {}

  async execute(command: Command): Promise<void> {
    if (this.current && this.current.next) {
      this.pruneFuture(this.current.next);
      this.current.next = null;
      this.tail = this.current;
    } else if (!this.current && this.head) {
      this.clear();
    }

    await command.execute();

    const node = new CommandNode(command);
    if (!this.head) {
      this.head = node;
      this.tail = node;
      this.current = node;
      this.size = 1;
      return;
    }

    if (!this.current) {
      this.head = node;
      this.tail = node;
      this.current = node;
      this.size = 1;
      return;
    }

    node.prev = this.current;
    this.current.next = node;
    this.current = node;
    this.tail = node;
    this.size += 1;

    while (this.size > this.maxSteps && this.head) {
      const oldHead: CommandNode = this.head;
      this.head = oldHead.next;
      if (this.head) {
        this.head.prev = null;
      }
      this.size -= 1;
    }
  }

  async undo(): Promise<Command | null> {
    if (!this.current) {
      return null;
    }
    const node = this.current;
    await node.command.undo();
    this.current = node.prev;
    return node.command;
  }

  async redo(): Promise<Command | null> {
    const target = this.current ? this.current.next : this.head;
    if (!target) {
      return null;
    }

    await target.command.execute();
    this.current = target;
    return target.command;
  }

  canUndo(): boolean {
    return this.current !== null;
  }

  canRedo(): boolean {
    if (!this.head) {
      return false;
    }
    if (!this.current) {
      return true;
    }
    return this.current.next !== null;
  }

  private pruneFuture(start: CommandNode): void {
    let cursor: CommandNode | null = start;
    while (cursor) {
      this.size -= 1;
      cursor = cursor.next;
    }
  }

  private clear(): void {
    this.head = null;
    this.tail = null;
    this.current = null;
    this.size = 0;
  }
}
